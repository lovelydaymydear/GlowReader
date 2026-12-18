package com.example.engine

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

internal enum class PrefetchEngineKind {
    ONLINE_MICROSOFT,
    ONLINE_RUST,
    NEURAL_OFFLINE,
    ANDROID_EXTERNAL_FILE,
    ANDROID_EXTERNAL_LIVE_FALLBACK
}

internal data class PrefetchEngineProfile(
    val workerConcurrency: Int,
    val maxAheadSegments: Int,
    val maxRamBytes: Long,
    val maxDiskBytes: Long,
    val idlePreloadSegments: Int
) {
    val maxTotalBytes: Long get() = maxRamBytes + maxDiskBytes
}

internal object PrefetchEngineProfiles {
    const val MB: Long = 1024L * 1024L

    fun maxAllowedConcurrency(
        kind: PrefetchEngineKind,
        hasDistinctDialogueModel: Boolean = false
    ): Int = when (kind) {
        PrefetchEngineKind.ONLINE_MICROSOFT -> 4
        PrefetchEngineKind.NEURAL_OFFLINE -> if (hasDistinctDialogueModel) 2 else 1
        PrefetchEngineKind.ANDROID_EXTERNAL_FILE -> 2
        PrefetchEngineKind.ONLINE_RUST,
        PrefetchEngineKind.ANDROID_EXTERNAL_LIVE_FALLBACK -> 1
    }

    fun forEngine(
        kind: PrefetchEngineKind,
        hasDistinctDialogueModel: Boolean = false,
        userThreadOverride: Int = 0
    ): PrefetchEngineProfile {
        val base = when (kind) {
            PrefetchEngineKind.ONLINE_MICROSOFT -> PrefetchEngineProfile(
                workerConcurrency = 4,
                maxAheadSegments = 64,
                maxRamBytes = 16L * MB,
                maxDiskBytes = 128L * MB,
                idlePreloadSegments = 12
            )
            PrefetchEngineKind.ONLINE_RUST -> PrefetchEngineProfile(
                workerConcurrency = 1,
                maxAheadSegments = 48,
                maxRamBytes = 16L * MB,
                maxDiskBytes = 128L * MB,
                idlePreloadSegments = 6
            )
            PrefetchEngineKind.NEURAL_OFFLINE -> PrefetchEngineProfile(
                workerConcurrency = if (hasDistinctDialogueModel) 2 else 1,
                maxAheadSegments = 64,
                maxRamBytes = 12L * MB,
                maxDiskBytes = 128L * MB,
                idlePreloadSegments = 6
            )
            PrefetchEngineKind.ANDROID_EXTERNAL_FILE -> PrefetchEngineProfile(
                workerConcurrency = 2,
                maxAheadSegments = 64,
                maxRamBytes = 12L * MB,
                maxDiskBytes = 128L * MB,
                idlePreloadSegments = 6
            )
            PrefetchEngineKind.ANDROID_EXTERNAL_LIVE_FALLBACK -> PrefetchEngineProfile(
                workerConcurrency = 1,
                maxAheadSegments = 5,
                maxRamBytes = 0L,
                maxDiskBytes = 0L,
                idlePreloadSegments = 0
            )
        }
        if (userThreadOverride <= 0) return base
        val maxAllowed = maxAllowedConcurrency(kind, hasDistinctDialogueModel)
        return base.copy(workerConcurrency = userThreadOverride.coerceIn(1, maxAllowed))
    }
}

internal data class SynthesizedSegment<M>(
    val pcmBytes: ByteArray,
    val metadata: M
)

/**
 * Bounded segment buffer that keeps the nearest upcoming PCM segments in RAM for zero-latency
 * handoff and spills farther completed segments to temporary files in [spillDir].
 *
 * Eviction and spilling are strictly ordered by distance from the active playback position
 * (never arbitrary map iteration order), so the next segment to be spoken is preserved first.
 */
internal class SpillableSegmentCache<M>(
    private val spillDir: File,
    initialMaxRamBytes: Long = 12L * PrefetchEngineProfiles.MB,
    initialMaxDiskBytes: Long = 128L * PrefetchEngineProfiles.MB
) {
    private class Entry<M>(
        val key: String,
        val chapterId: String,
        val segmentIndex: Int,
        val sizeBytes: Int,
        val metadata: M,
        var pcmBytes: ByteArray?,
        var diskFile: File?
    )

    private val lock = Any()
    private val entries = HashMap<String, Entry<M>>()
    private val fileSeq = AtomicLong(0L)
    private val cleanedOrphans = AtomicBoolean(false)

    private var maxRamBytes: Long = initialMaxRamBytes.coerceAtLeast(0L)
    private var maxDiskBytes: Long = initialMaxDiskBytes.coerceAtLeast(0L)
    private var ramBytes: Long = 0L
    private var diskBytes: Long = 0L

    fun updateLimits(ramBytesLimit: Long, diskBytesLimit: Long) {
        synchronized(lock) {
            maxRamBytes = ramBytesLimit.coerceAtLeast(0L)
            maxDiskBytes = diskBytesLimit.coerceAtLeast(0L)
        }
    }

    fun put(
        key: String,
        chapterId: String,
        segmentIndex: Int,
        pcmBytes: ByteArray,
        metadata: M,
        activeChapterId: String? = chapterId,
        protectedChapterId: String? = null
    ) {
        ensureOrphansCleaned()
        synchronized(lock) {
            removeLocked(key)
            val entry = Entry(
                key = key,
                chapterId = chapterId,
                segmentIndex = segmentIndex,
                sizeBytes = pcmBytes.size,
                metadata = metadata,
                pcmBytes = pcmBytes,
                diskFile = null
            )
            entries[key] = entry
            ramBytes += pcmBytes.size
            spillOrEvictLocked(activeChapterId, protectedChapterId)
        }
    }

    fun take(key: String): SynthesizedSegment<M>? {
        synchronized(lock) {
            val entry = entries.remove(key) ?: return null
            val inMemory = entry.pcmBytes
            if (inMemory != null) {
                ramBytes = (ramBytes - entry.sizeBytes).coerceAtLeast(0L)
                return SynthesizedSegment(inMemory, entry.metadata)
            }
            val file = entry.diskFile ?: return null
            diskBytes = (diskBytes - entry.sizeBytes).coerceAtLeast(0L)
            val bytes = runCatching { file.readBytes() }.getOrNull()
            runCatching { file.delete() }
            if (bytes == null || bytes.isEmpty()) return null
            return SynthesizedSegment(bytes, entry.metadata)
        }
    }

    fun contains(key: String): Boolean = synchronized(lock) { entries.containsKey(key) }

    fun removeByIndex(chapterId: String, segmentIndex: Int) {
        synchronized(lock) {
            val toRemove = entries.values
                .filter { it.chapterId == chapterId && it.segmentIndex == segmentIndex }
                .map { it.key }
            toRemove.forEach { removeLocked(it) }
        }
    }

    fun pruneBehind(chapterId: String, minKeepIndex: Int, maxKeepIndex: Int = Int.MAX_VALUE) {
        synchronized(lock) {
            val toRemove = entries.values
                .filter { it.chapterId == chapterId && (it.segmentIndex < minKeepIndex || it.segmentIndex > maxKeepIndex) }
                .map { it.key }
            toRemove.forEach { removeLocked(it) }
        }
    }

    fun pruneExceptChapters(keepChapterIds: Set<String>) {
        synchronized(lock) {
            val toRemove = entries.values
                .filter { it.chapterId !in keepChapterIds }
                .map { it.key }
            toRemove.forEach { removeLocked(it) }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            entries.values.forEach { entry ->
                entry.diskFile?.let { runCatching { it.delete() } }
            }
            entries.clear()
            ramBytes = 0L
            diskBytes = 0L
        }
        cleanedOrphans.set(true)
        runCatching {
            if (spillDir.exists()) {
                spillDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.name.startsWith(SPILL_PREFIX) && file.name.endsWith(SPILL_SUFFIX)) {
                        runCatching { file.delete() }
                    }
                }
            }
        }
    }

    fun size(): Int = synchronized(lock) { entries.size }
    fun ramBytes(): Long = synchronized(lock) { ramBytes }
    fun diskBytes(): Long = synchronized(lock) { diskBytes }
    fun totalBytes(): Long = synchronized(lock) { ramBytes + diskBytes }

    private fun removeLocked(key: String) {
        val prev = entries.remove(key) ?: return
        if (prev.pcmBytes != null) {
            ramBytes = (ramBytes - prev.sizeBytes).coerceAtLeast(0L)
        } else if (prev.diskFile != null) {
            diskBytes = (diskBytes - prev.sizeBytes).coerceAtLeast(0L)
            runCatching { prev.diskFile?.delete() }
        }
    }

    private fun spillOrEvictLocked(activeChapterId: String?, protectedChapterId: String? = null) {
        while (ramBytes > maxRamBytes) {
            var ramCount = 0
            var farthest: Entry<M>? = null
            for (entry in entries.values) {
                if (entry.pcmBytes == null) continue
                ramCount++
                val cur = farthest
                if (cur == null || isFarther(entry, cur, activeChapterId, protectedChapterId)) {
                    farthest = entry
                }
            }
            val candidate = farthest ?: break
            val bytes = candidate.pcmBytes ?: break

            // Always allow a single nearest segment to remain hot when RAM limit is positive,
            // so a very long sentence does not bounce to disk before playback consumes it.
            if (ramCount <= 1 && maxRamBytes > 0L) break

            val canSpill = maxDiskBytes > 0L && (diskBytes + candidate.sizeBytes) <= maxDiskBytes
            if (canSpill) {
                val targetFile = writeSpillFile(bytes)
                if (targetFile != null) {
                    candidate.pcmBytes = null
                    candidate.diskFile = targetFile
                    ramBytes = (ramBytes - candidate.sizeBytes).coerceAtLeast(0L)
                    diskBytes += candidate.sizeBytes
                    continue
                }
            }
            if (ramCount <= 1) break
            entries.remove(candidate.key)
            ramBytes = (ramBytes - candidate.sizeBytes).coerceAtLeast(0L)
        }

        while (diskBytes > maxDiskBytes) {
            var farthestDisk: Entry<M>? = null
            for (entry in entries.values) {
                if (entry.diskFile == null) continue
                val cur = farthestDisk
                if (cur == null || isFarther(entry, cur, activeChapterId, protectedChapterId)) {
                    farthestDisk = entry
                }
            }
            val candidate = farthestDisk ?: break
            removeLocked(candidate.key)
        }
    }

    private fun chapterPriorityRank(chapterId: String, activeChapterId: String?, protectedChapterId: String?): Int =
        when {
            protectedChapterId != null && chapterId == protectedChapterId -> 0
            activeChapterId != null && chapterId == activeChapterId -> 1
            else -> 2
        }

    private fun isFarther(
        a: Entry<M>,
        b: Entry<M>,
        activeChapterId: String?,
        protectedChapterId: String?
    ): Boolean {
        val aRank = chapterPriorityRank(a.chapterId, activeChapterId, protectedChapterId)
        val bRank = chapterPriorityRank(b.chapterId, activeChapterId, protectedChapterId)
        if (aRank != bRank) return aRank > bRank
        return a.segmentIndex > b.segmentIndex
    }

    private fun writeSpillFile(bytes: ByteArray): File? = runCatching {
        if (!spillDir.exists()) spillDir.mkdirs()
        val file = File(spillDir, "$SPILL_PREFIX${fileSeq.incrementAndGet()}$SPILL_SUFFIX")
        file.writeBytes(bytes)
        file
    }.getOrNull()

    private fun ensureOrphansCleaned() {
        if (!cleanedOrphans.compareAndSet(false, true)) return
        runCatching {
            if (spillDir.exists()) {
                spillDir.listFiles()?.forEach { file ->
                    if (file.isFile && file.name.startsWith(SPILL_PREFIX) && file.name.endsWith(SPILL_SUFFIX)) {
                        runCatching { file.delete() }
                    }
                }
            }
        }
    }

    private companion object {
        const val SPILL_PREFIX = "seg_"
        const val SPILL_SUFFIX = ".pcm"
    }
}

/**
 * Coordinates continuous, strictly ordered background pre-generation across a chapter.
 *
 * Workers always pick the lowest unbuffered, non-in-flight segment index at or after [minIndex],
 * apply backpressure once the horizon or combined RAM+disk byte budget is filled, wake up as soon
 * as playback advances, and survive [pause] without throwing away already-completed segments.
 */
internal class OrderedChapterPrefetchCoordinator<M>(
    private val scope: CoroutineScope,
    spillDir: File,
    private val workerDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private class InFlightEntry(
        val chapterId: String,
        val index: Int,
        val segJob: CompletableJob,
        val done: CompletableDeferred<Unit>
    )

    private data class Claim(
        val index: Int,
        val key: String,
        val entry: InFlightEntry
    )

    private data class ProgressSnapshot(
        val completed: Int,
        val total: Int,
        val bufferedAhead: Int
    )

    private data class ProgressEvent(
        val cb: (Int, Int, Int) -> Unit,
        val completed: Int,
        val total: Int,
        val bufferedAhead: Int
    )

    private val lock = Any()
    private val cache = SpillableSegmentCache<M>(spillDir)
    private val inFlight = HashMap<String, InFlightEntry>()
    private val skippedKeys = HashSet<String>()
    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)

    private var sessionId: Long = 0L
    private var activeChapterId: String? = null
    private var protectedChapterId: String? = null
    private var activeSessionTag: String? = null
    private var activeProfile: PrefetchEngineProfile =
        PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_FILE)
    private var totalSegments: Int = 0
    private var minIndex: Int = 0
    private var progressAnchorIndex: Int = 0
    private var stopAtHorizon: Boolean = false
    private var chapterBufferedNotified: Boolean = false
    private var hasEmittedProgress: Boolean = false
    private var progressStoppedNotified: Boolean = false
    private var lastReportedCompleted: Int = 0
    private var lastReportedTotal: Int = 0
    private var lastReportedAhead: Int = -1
    private var poolJob: Job? = null

    private var keyForIndex: (Int) -> String = { it.toString() }
    private var shouldContinue: () -> Boolean = { true }
    private var synthesize: suspend (Int) -> SynthesizedSegment<M>? = { null }
    private var onChapterBuffered: (() -> Unit)? = null
    private var onProgress: ((completed: Int, total: Int, bufferedAhead: Int) -> Unit)? = null
    private var onStopped: ((completed: Int, total: Int, finished: Boolean) -> Unit)? = null

    fun startOrAdvance(
        chapterId: String,
        nextIndex: Int,
        totalSegments: Int,
        profile: PrefetchEngineProfile,
        sessionTag: String,
        stopAtHorizon: Boolean = false,
        protectedChapterId: String? = null,
        onChapterBuffered: (() -> Unit)? = null,
        onProgress: ((completed: Int, total: Int, bufferedAhead: Int) -> Unit)? = null,
        onStopped: ((completed: Int, total: Int, finished: Boolean) -> Unit)? = null,
        keyForIndex: (Int) -> String,
        shouldContinue: () -> Boolean,
        synthesize: suspend (Int) -> SynthesizedSegment<M>?
    ) {
        val safeNext = nextIndex.coerceAtLeast(0)
        val safeTotal = totalSegments.coerceAtLeast(0)
        var launchSessionId: Long? = null
        var workerCount = 0
        var immediateBufferedCallback: (() -> Unit)? = null
        var previousStoppedCallback: Triple<(Int, Int, Boolean) -> Unit, Int, Int>? = null
        var initialProgressEvent: ProgressEvent? = null

        synchronized(lock) {
            val tagChanged = activeSessionTag != null && activeSessionTag != sessionTag
            val chapterChanged = activeChapterId != null && activeChapterId != chapterId
            val modeChanged = activeChapterId == chapterId && this.stopAtHorizon != stopAtHorizon
            val isFreshTarget = activeChapterId == null || tagChanged || chapterChanged || modeChanged

            if (isFreshTarget && hasEmittedProgress && !progressStoppedNotified) {
                this.onStopped?.let { prevCb ->
                    previousStoppedCallback = Triple(prevCb, lastReportedCompleted, lastReportedTotal)
                }
                progressStoppedNotified = true
            }

            if (tagChanged) {
                cache.clearAll()
                skippedKeys.clear()
                chapterBufferedNotified = false
            } else if (chapterChanged) {
                skippedKeys.clear()
                chapterBufferedNotified = false
            }

            if (isFreshTarget) {
                progressAnchorIndex = if (stopAtHorizon) safeNext else 0
                hasEmittedProgress = false
                progressStoppedNotified = false
                lastReportedCompleted = 0
                lastReportedTotal = 0
                lastReportedAhead = -1
            }

            cache.updateLimits(profile.maxRamBytes, profile.maxDiskBytes)
            cache.pruneBehind(chapterId, minKeepIndex = safeNext)

            // Cancel in-flight work that is now behind the playback cursor or for a different session.
            val staleKeys = inFlight.entries
                .filter { (_, entry) -> entry.chapterId != chapterId || entry.index < safeNext || tagChanged }
                .map { it.key }
            staleKeys.forEach { k ->
                inFlight.remove(k)?.let { entry ->
                    entry.segJob.cancel()
                    entry.done.complete(Unit)
                }
            }

            this.keyForIndex = keyForIndex
            this.shouldContinue = shouldContinue
            this.synthesize = synthesize
            this.onChapterBuffered = onChapterBuffered
            this.onProgress = onProgress
            this.onStopped = onStopped
            this.totalSegments = safeTotal
            this.minIndex = safeNext
            this.stopAtHorizon = stopAtHorizon
            this.activeSessionTag = sessionTag
            this.protectedChapterId = protectedChapterId

            val canReusePool = poolJob?.isActive == true &&
                activeChapterId == chapterId &&
                !tagChanged &&
                activeProfile.workerConcurrency == profile.workerConcurrency

            this.activeChapterId = chapterId
            this.activeProfile = profile

            if (safeNext >= safeTotal || profile.workerConcurrency <= 0 || profile.maxAheadSegments <= 0) {
                if (!canReusePool) {
                    cancelPoolLocked()
                }
                if (safeNext >= safeTotal && !stopAtHorizon && !chapterBufferedNotified && onChapterBuffered != null) {
                    chapterBufferedNotified = true
                    immediateBufferedCallback = onChapterBuffered
                }
            } else {
                val snap = computeProgressLocked()
                if (snap.total > 0 && snap.completed < snap.total && (onProgress != null || onStopped != null)) {
                    val aheadChanged = snap.bufferedAhead != lastReportedAhead
                    val meaningfulAdvance = !hasEmittedProgress ||
                        aheadChanged ||
                        snap.total != lastReportedTotal ||
                        (snap.bufferedAhead > 0 && snap.completed != lastReportedCompleted)
                    if (meaningfulAdvance) {
                        hasEmittedProgress = true
                        progressStoppedNotified = false
                        lastReportedCompleted = snap.completed
                        lastReportedTotal = snap.total
                        lastReportedAhead = snap.bufferedAhead
                        if (onProgress != null) {
                            initialProgressEvent = ProgressEvent(onProgress, snap.completed, snap.total, snap.bufferedAhead)
                        }
                    }
                }
                if (!canReusePool) {
                    cancelPoolLocked()
                    sessionId++
                    launchSessionId = sessionId
                    workerCount = profile.workerConcurrency
                }
            }
        }

        previousStoppedCallback?.let { (cb, done, total) ->
            runCatching { cb(done, total, false) }
        }
        initialProgressEvent?.let { ev ->
            runCatching { ev.cb(ev.completed, ev.total, ev.bufferedAhead) }
        }

        if (immediateBufferedCallback != null) {
            runCatching { immediateBufferedCallback?.invoke() }
            return
        }

        val sid = launchSessionId
        if (sid != null) {
            val job = scope.launch(workerDispatcher) {
                supervisorScope {
                    repeat(workerCount) {
                        launch { runWorkerLoop(sid, chapterId) }
                    }
                }
            }
            synchronized(lock) {
                if (sessionId == sid) {
                    poolJob = job
                } else {
                    job.cancel()
                }
            }
        } else {
            wakeSignal.trySend(Unit)
        }
    }

    /**
     * Stops active background workers and cancels unfinished in-flight requests while keeping all
     * already-completed buffered segments (RAM + disk) so resuming playback is instant.
     */
    fun pause() {
        var stoppedEvent: Triple<(Int, Int, Boolean) -> Unit, Int, Int>? = null
        synchronized(lock) {
            sessionId++
            cancelPoolLocked()
            inFlight.values.forEach { entry ->
                entry.segJob.cancel()
                entry.done.complete(Unit)
            }
            inFlight.clear()
            skippedKeys.clear()
            if (hasEmittedProgress && !progressStoppedNotified) {
                onStopped?.let { cb ->
                    stoppedEvent = Triple(cb, lastReportedCompleted, lastReportedTotal)
                }
                progressStoppedNotified = true
            }
        }
        stoppedEvent?.let { (cb, done, total) -> runCatching { cb(done, total, false) } }
        wakeSignal.trySend(Unit)
    }

    /**
     * Keeps buffered segments (and optionally active workers) for [keepChapterIds] while
     * dropping all other chapters. Used for seamless transitions into an already pre-generated
     * next chapter.
     */
    fun pruneExceptChapters(keepChapterIds: Set<String>, pauseIfNotInKeep: Boolean = true) {
        var stoppedEvent: Triple<(Int, Int, Boolean) -> Unit, Int, Int>? = null
        synchronized(lock) {
            val active = activeChapterId
            if (pauseIfNotInKeep && active != null && active !in keepChapterIds) {
                sessionId++
                cancelPoolLocked()
                inFlight.values.forEach { entry ->
                    entry.segJob.cancel()
                    entry.done.complete(Unit)
                }
                inFlight.clear()
                skippedKeys.clear()
                if (hasEmittedProgress && !progressStoppedNotified) {
                    onStopped?.let { cb ->
                        stoppedEvent = Triple(cb, lastReportedCompleted, lastReportedTotal)
                    }
                    progressStoppedNotified = true
                }
                activeChapterId = null
                hasEmittedProgress = false
                lastReportedCompleted = 0
                lastReportedTotal = 0
                lastReportedAhead = -1
                onProgress = null
                onStopped = null
            } else if (active != null && active in keepChapterIds) {
                val stale = inFlight.entries
                    .filter { (_, entry) -> entry.chapterId !in keepChapterIds }
                    .map { it.key }
                stale.forEach { k ->
                    inFlight.remove(k)?.let { entry ->
                        entry.segJob.cancel()
                        entry.done.complete(Unit)
                    }
                }
            }
            if (protectedChapterId != null && protectedChapterId !in keepChapterIds) {
                protectedChapterId = null
            }
            cache.pruneExceptChapters(keepChapterIds)
        }
        stoppedEvent?.let { (cb, done, total) -> runCatching { cb(done, total, false) } }
        wakeSignal.trySend(Unit)
    }

    /** Stops workers, cancels in-flight requests, and wipes both RAM and spilled disk buffers. */
    fun clearAll() {
        var stoppedEvent: Triple<(Int, Int, Boolean) -> Unit, Int, Int>? = null
        synchronized(lock) {
            sessionId++
            cancelPoolLocked()
            inFlight.values.forEach { entry ->
                entry.segJob.cancel()
                entry.done.complete(Unit)
            }
            inFlight.clear()
            skippedKeys.clear()
            if (hasEmittedProgress && !progressStoppedNotified) {
                onStopped?.let { cb ->
                    stoppedEvent = Triple(cb, lastReportedCompleted, lastReportedTotal)
                }
                progressStoppedNotified = true
            }
            activeChapterId = null
            protectedChapterId = null
            activeSessionTag = null
            onChapterBuffered = null
            onProgress = null
            onStopped = null
            chapterBufferedNotified = false
            hasEmittedProgress = false
            progressStoppedNotified = false
            progressAnchorIndex = 0
            lastReportedCompleted = 0
            lastReportedTotal = 0
            lastReportedAhead = -1
            totalSegments = 0
            minIndex = 0
            cache.clearAll()
        }
        stoppedEvent?.let { (cb, done, total) -> runCatching { cb(done, total, false) } }
        wakeSignal.trySend(Unit)
    }

    /** Drops a single buffered or in-flight segment (for example after slicing a sentence on tap). */
    fun invalidateSegment(chapterId: String, segmentIndex: Int) {
        synchronized(lock) {
            cache.removeByIndex(chapterId, segmentIndex)
            val matching = inFlight.entries
                .filter { (_, entry) -> entry.chapterId == chapterId && entry.index == segmentIndex }
                .map { it.key }
            matching.forEach { k ->
                inFlight.remove(k)?.let { entry ->
                    entry.segJob.cancel()
                    entry.done.complete(Unit)
                }
                skippedKeys.remove(k)
            }
            if (activeChapterId == chapterId) {
                runCatching { keyForIndex(segmentIndex) }.getOrNull()?.let { skippedKeys.remove(it) }
            }
        }
        wakeSignal.trySend(Unit)
    }

    /**
     * Returns a completed buffered segment immediately, or suspends until its currently running
     * worker finishes. When [cancelIfInFlight] is true (used by low-latency Kokoro/Paradee streaming),
     * an unfinished prefetch is optionally awaited for up to [maxAwaitIfInFlightMs] so nearly-done
     * synthesis is reused instead of discarded; if still running, it is cancelled and `null` returned.
     */
    suspend fun takeOrAwait(
        key: String,
        cancelIfInFlight: Boolean = false,
        maxAwaitIfInFlightMs: Long = 0L
    ): SynthesizedSegment<M>? {
        val pending: InFlightEntry = synchronized(lock) {
            cache.take(key)?.let {
                wakeSignal.trySend(Unit)
                return it
            }
            val entry = inFlight[key] ?: return null
            if (cancelIfInFlight && maxAwaitIfInFlightMs <= 0L) {
                inFlight.remove(key)
                entry.segJob.cancel()
                entry.done.complete(Unit)
                return null
            }
            entry
        }

        if (cancelIfInFlight && maxAwaitIfInFlightMs > 0L) {
            val finished = withTimeoutOrNull(maxAwaitIfInFlightMs) {
                pending.done.await()
            }
            if (finished == null) {
                synchronized(lock) {
                    if (inFlight[key] === pending) {
                        inFlight.remove(key)
                        pending.segJob.cancel()
                        pending.done.complete(Unit)
                    }
                }
                return cache.take(key)?.also { wakeSignal.trySend(Unit) }
            }
        } else {
            pending.done.await()
        }
        return cache.take(key)?.also { wakeSignal.trySend(Unit) }
    }

    fun hasBuffered(key: String): Boolean = cache.contains(key)

    /**
     * Returns true when every segment in [fromIndex, totalCount) for [chapterId] is either already
     * buffered in RAM/disk or explicitly marked skipped (e.g., blank/image/punctuation segment).
     */
    fun isRangeBufferedOrSkipped(
        chapterId: String,
        fromIndex: Int,
        totalCount: Int,
        keyForIndex: (Int) -> String
    ): Boolean = synchronized(lock) {
        if (fromIndex >= totalCount) return@synchronized true
        val checkSkipped = activeChapterId == chapterId
        for (idx in fromIndex until totalCount) {
            val k = keyForIndex(idx)
            if (!cache.contains(k) && !(checkSkipped && skippedKeys.contains(k))) {
                return@synchronized false
            }
        }
        true
    }
    fun currentChapterId(): String? = synchronized(lock) { activeChapterId }
    fun isRunning(): Boolean = synchronized(lock) { poolJob?.isActive == true }
    fun bufferedCount(): Int = cache.size()
    fun bufferedRamBytes(): Long = cache.ramBytes()
    fun bufferedDiskBytes(): Long = cache.diskBytes()

    private suspend fun runWorkerLoop(expectedSessionId: Long, chapterId: String) {
        val workerJob = currentCoroutineContext().job
        while (currentCoroutineContext().isActive) {
            val checkFn = synchronized(lock) {
                if (sessionId != expectedSessionId) return
                shouldContinue
            }
            if (!runCatching { checkFn() }.getOrDefault(false)) {
                var stoppedEvent: Triple<(Int, Int, Boolean) -> Unit, Int, Int>? = null
                synchronized(lock) {
                    if (sessionId == expectedSessionId && hasEmittedProgress && !progressStoppedNotified) {
                        onStopped?.let { cb ->
                            stoppedEvent = Triple(cb, lastReportedCompleted, lastReportedTotal)
                        }
                        progressStoppedNotified = true
                    }
                }
                stoppedEvent?.let { (cb, done, total) -> runCatching { cb(done, total, false) } }
                break
            }

            val claim = claimNextIndex(expectedSessionId, chapterId, workerJob)
            if (claim == null) {
                var keepWaiting = false
                var bufferedCallback: (() -> Unit)? = null
                var finalProgressEvent: ProgressEvent? = null
                var finishedEvent: Triple<(Int, Int, Boolean) -> Unit, Int, Int>? = null
                synchronized(lock) {
                    keepWaiting = hasRemainingWorkLocked(expectedSessionId, chapterId)
                    if (!keepWaiting &&
                        sessionId == expectedSessionId &&
                        activeChapterId == chapterId &&
                        inFlight.isEmpty()
                    ) {
                        if (hasEmittedProgress && !progressStoppedNotified) {
                            val snap = computeProgressLocked()
                            val done = snap.completed
                            val total = snap.total
                            val finalDone = if (done >= total || (stopAtHorizon && activeProfile.maxTotalBytes > 0L && cache.totalBytes() >= activeProfile.maxTotalBytes)) {
                                total.coerceAtLeast(done)
                            } else {
                                done
                            }
                            if (total > 0 && (finalDone != lastReportedCompleted || snap.bufferedAhead != lastReportedAhead)) {
                                lastReportedCompleted = finalDone
                                lastReportedTotal = total
                                lastReportedAhead = snap.bufferedAhead
                                onProgress?.let { cb ->
                                    finalProgressEvent = ProgressEvent(cb, finalDone, total, snap.bufferedAhead)
                                }
                            }
                            progressStoppedNotified = true
                            onStopped?.let { cb ->
                                finishedEvent = Triple(cb, finalDone, total)
                            }
                        }
                        if (!stopAtHorizon &&
                            !chapterBufferedNotified &&
                            onChapterBuffered != null
                        ) {
                            chapterBufferedNotified = true
                            bufferedCallback = onChapterBuffered
                        }
                    }
                }
                finalProgressEvent?.let { ev -> runCatching { ev.cb(ev.completed, ev.total, ev.bufferedAhead) } }
                finishedEvent?.let { (cb, done, total) -> runCatching { cb(done, total, true) } }
                if (bufferedCallback != null) {
                    runCatching { bufferedCallback?.invoke() }
                }
                if (!keepWaiting) break
                withTimeoutOrNull(350L) { wakeSignal.receive() }
                continue
            }

            val synthFn = synchronized(lock) { synthesize }
            var produced: SynthesizedSegment<M>? = null
            var cancelled = false
            try {
                produced = withContext(claim.entry.segJob) { synthFn(claim.index) }
            } catch (ce: CancellationException) {
                cancelled = true
                if (!currentCoroutineContext().isActive) {
                    completeClaim(expectedSessionId, chapterId, claim, null, wasCancelled = true)
                    throw ce
                }
                // Only this single segment was cancelled (e.g. cursor jumped ahead); stay alive.
            } catch (_: Throwable) {
                produced = null
            } finally {
                val entryCancelled = cancelled || claim.entry.segJob.isCancelled
                completeClaim(expectedSessionId, chapterId, claim, if (entryCancelled) null else produced, entryCancelled)
                wakeSignal.trySend(Unit)
            }
        }
    }

    private fun claimNextIndex(
        expectedSessionId: Long,
        chapterId: String,
        workerJob: Job
    ): Claim? = synchronized(lock) {
        if (sessionId != expectedSessionId || activeChapterId != chapterId) return null
        val profile = activeProfile
        val start = minIndex
        val horizon = minOf(totalSegments, start + profile.maxAheadSegments)
        if (start >= horizon) return null
        val overBudget = profile.maxTotalBytes > 0L && cache.totalBytes() >= profile.maxTotalBytes
        val limit = if (overBudget) minOf(horizon, start + 1) else horizon

        for (idx in start until limit) {
            val key = keyForIndex(idx)
            if (cache.contains(key) || inFlight.containsKey(key) || skippedKeys.contains(key)) continue
            val entry = InFlightEntry(
                chapterId = chapterId,
                index = idx,
                segJob = Job(workerJob),
                done = CompletableDeferred()
            )
            inFlight[key] = entry
            return Claim(idx, key, entry)
        }
        null
    }

    private fun completeClaim(
        expectedSessionId: Long,
        chapterId: String,
        claim: Claim,
        result: SynthesizedSegment<M>?,
        wasCancelled: Boolean
    ) {
        var progressEvent: ProgressEvent? = null
        synchronized(lock) {
            val current = inFlight[claim.key]
            if (current === claim.entry) {
                inFlight.remove(claim.key)
            }
            val stillValid = !wasCancelled &&
                sessionId == expectedSessionId &&
                activeChapterId == chapterId &&
                claim.index >= minIndex
            if (stillValid) {
                if (result != null && result.pcmBytes.isNotEmpty()) {
                    cache.put(
                        key = claim.key,
                        chapterId = chapterId,
                        segmentIndex = claim.index,
                        pcmBytes = result.pcmBytes,
                        metadata = result.metadata,
                        activeChapterId = activeChapterId,
                        protectedChapterId = protectedChapterId
                    )
                } else {
                    skippedKeys.add(claim.key)
                }
                val cb = onProgress
                if (cb != null && hasEmittedProgress && !progressStoppedNotified) {
                    val snap = computeProgressLocked()
                    if (snap.total > 0 && (snap.completed != lastReportedCompleted || snap.total != lastReportedTotal || snap.bufferedAhead != lastReportedAhead)) {
                        lastReportedCompleted = snap.completed
                        lastReportedTotal = snap.total
                        lastReportedAhead = snap.bufferedAhead
                        progressEvent = ProgressEvent(cb, snap.completed, snap.total, snap.bufferedAhead)
                    }
                }
            }
            claim.entry.segJob.complete()
            claim.entry.done.complete(Unit)
        }
        progressEvent?.let { ev -> runCatching { ev.cb(ev.completed, ev.total, ev.bufferedAhead) } }
    }

    private fun computeProgressLocked(): ProgressSnapshot {
        val totalSegs = totalSegments
        if (totalSegs <= 0) return ProgressSnapshot(0, 0, 0)
        val start = if (stopAtHorizon) progressAnchorIndex.coerceIn(0, totalSegs) else 0
        val end = if (stopAtHorizon) {
            minOf(totalSegs, start + activeProfile.maxAheadSegments)
        } else {
            totalSegs
        }
        val total = (end - start).coerceAtLeast(0)
        if (total <= 0) return ProgressSnapshot(0, 0, 0)
        val cursor = minIndex.coerceIn(start, end)
        var done = cursor - start
        var bufferedAhead = 0
        for (idx in cursor until end) {
            val key = keyForIndex(idx)
            val buffered = cache.contains(key)
            if (buffered) bufferedAhead++
            if (buffered || skippedKeys.contains(key)) {
                done++
            }
        }
        val monotonic = if (hasEmittedProgress && lastReportedTotal == total) {
            maxOf(done, lastReportedCompleted).coerceAtMost(total)
        } else {
            done.coerceIn(0, total)
        }
        return ProgressSnapshot(monotonic, total, bufferedAhead)
    }

    private fun hasRemainingWorkLocked(expectedSessionId: Long, chapterId: String): Boolean {
        if (sessionId != expectedSessionId || activeChapterId != chapterId) return false
        val start = minIndex
        val total = totalSegments
        if (start >= total) return false
        val limit = if (stopAtHorizon) minOf(total, start + activeProfile.maxAheadSegments) else total
        if (stopAtHorizon && activeProfile.maxTotalBytes > 0L && cache.totalBytes() >= activeProfile.maxTotalBytes) {
            return false
        }
        for (idx in start until limit) {
            val key = keyForIndex(idx)
            if (!cache.contains(key) && !inFlight.containsKey(key) && !skippedKeys.contains(key)) {
                return true
            }
        }
        return false
    }

    private fun cancelPoolLocked() {
        poolJob?.cancel()
        poolJob = null
    }
}
