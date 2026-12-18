package com.example.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.StandardCharsets

data class OnnxOpsetImport(
    val domain: String,
    val version: Long
)

data class OnnxCompatResult(
    val fileName: String,
    val originalIrVersion: Long?,
    val finalIrVersion: Long?,
    val opsets: List<OnnxOpsetImport>,
    val patched: Boolean,
    val error: String? = null
)

/**
 * Inspects and patches ONNX `ModelProto.ir_version` (protobuf field 1, varint) in place using
 * [RandomAccessFile] so large model payloads (`graph`, field 7) are skipped in O(1) without loading
 * the file into memory.
 *
 * Prebuilt `sherpa-onnx` Android AARs statically link ONNX Runtime 1.17.x (max IR version 9,
 * max `ai.onnx` opset 20), whereas newer Python `onnx` exports (such as multilingual Pocket TTS
 * models) stamp `ir_version = 10` even when their graph uses opset 14–18.
 */
object OnnxModelCompat {

    const val SHERPA_MAX_ONNX_IR_VERSION = 9
    const val SHERPA_MAX_ONNX_OPSET = 20

    private const val FIELD_IR_VERSION = 1L
    private const val FIELD_OPSET_IMPORT = 8L

    private const val WIRE_VARINT = 0
    private const val WIRE_64BIT = 1
    private const val WIRE_LENGTH_DELIMITED = 2
    private const val WIRE_32BIT = 5

    private const val MAX_OPSET_ENTRY_BYTES = 4096L

    private val MAX_IR_REGEX = Regex("""max supported IR version:\s*(\d+)""", RegexOption.IGNORE_CASE)

    fun ensureDirectoryIrCompatible(
        dir: File,
        maxIrVersion: Int = SHERPA_MAX_ONNX_IR_VERSION
    ): List<OnnxCompatResult> {
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".onnx", ignoreCase = true) }
            .sortedBy { it.name }
            .map { patchIrVersionIfNeeded(it, maxIrVersion) }
    }

    fun patchIrVersionIfNeeded(
        file: File,
        maxIrVersion: Int = SHERPA_MAX_ONNX_IR_VERSION
    ): OnnxCompatResult {
        if (!file.isFile || file.length() < 2L) {
            return OnnxCompatResult(
                fileName = file.name,
                originalIrVersion = null,
                finalIrVersion = null,
                opsets = emptyList(),
                patched = false,
                error = "Arquivo ONNX ausente ou vazio."
            )
        }
        val clampedMax = maxIrVersion.coerceIn(1, 127)
        val opsets = ArrayList<OnnxOpsetImport>(4)
        val patchOffsets = ArrayList<Long>(1)
        var originalIr: Long? = null
        var unpatchableIr = false
        var scanError: String? = null

        try {
            RandomAccessFile(file, "r").use { raf ->
                val fileLen = raf.length()
                while (raf.filePointer < fileLen) {
                    val tag = readVarint(raf) ?: run {
                        scanError = "Cabeçalho protobuf truncado."
                        break
                    }
                    if (tag == 0L) {
                        scanError = "Tag protobuf inválida (0)."
                        break
                    }
                    val fieldNumber = tag ushr 3
                    val wireType = (tag and 0x07L).toInt()
                    when (wireType) {
                        WIRE_VARINT -> {
                            val valueStart = raf.filePointer
                            val value = readVarint(raf) ?: run {
                                scanError = "Varint protobuf truncado."
                                break
                            }
                            val valueLen = raf.filePointer - valueStart
                            if (fieldNumber == FIELD_IR_VERSION) {
                                originalIr = value
                                if (value > clampedMax.toLong()) {
                                    if (value <= 127L && valueLen == 1L) {
                                        patchOffsets.add(valueStart)
                                    } else {
                                        unpatchableIr = true
                                    }
                                }
                            }
                        }
                        WIRE_64BIT -> {
                            if (fileLen - raf.filePointer < 8L) {
                                scanError = "Campo fixed64 truncado."
                                break
                            }
                            raf.seek(raf.filePointer + 8L)
                        }
                        WIRE_LENGTH_DELIMITED -> {
                            val length = readVarint(raf) ?: run {
                                scanError = "Tamanho de campo protobuf truncado."
                                break
                            }
                            val remaining = fileLen - raf.filePointer
                            if (length < 0L || length > remaining) {
                                scanError = "Campo length-delimited inválido ($length)."
                                break
                            }
                            if (fieldNumber == FIELD_OPSET_IMPORT && length in 1L..MAX_OPSET_ENTRY_BYTES) {
                                val buf = ByteArray(length.toInt())
                                raf.readFully(buf)
                                parseOpsetImport(buf)?.let(opsets::add)
                            } else {
                                raf.seek(raf.filePointer + length)
                            }
                        }
                        WIRE_32BIT -> {
                            if (fileLen - raf.filePointer < 4L) {
                                scanError = "Campo fixed32 truncado."
                                break
                            }
                            raf.seek(raf.filePointer + 4L)
                        }
                        else -> {
                            scanError = "Wire type protobuf não suportado ($wireType)."
                            break
                        }
                    }
                }
            }
        } catch (e: Exception) {
            return OnnxCompatResult(
                fileName = file.name,
                originalIrVersion = originalIr,
                finalIrVersion = originalIr,
                opsets = opsets,
                patched = false,
                error = e.localizedMessage ?: "Falha ao inspecionar arquivo ONNX."
            )
        }

        if (patchOffsets.isEmpty()) {
            val err = if (unpatchableIr) {
                "ir_version=$originalIr não pode ser ajustado in-place."
            } else {
                scanError
            }
            return OnnxCompatResult(
                fileName = file.name,
                originalIrVersion = originalIr,
                finalIrVersion = originalIr,
                opsets = opsets,
                patched = false,
                error = err
            )
        }

        return try {
            RandomAccessFile(file, "rw").use { raf ->
                for (offset in patchOffsets) {
                    raf.seek(offset)
                    raf.writeByte(clampedMax)
                }
            }
            OnnxCompatResult(
                fileName = file.name,
                originalIrVersion = originalIr,
                finalIrVersion = clampedMax.toLong(),
                opsets = opsets,
                patched = true,
                error = scanError
            )
        } catch (e: Exception) {
            OnnxCompatResult(
                fileName = file.name,
                originalIrVersion = originalIr,
                finalIrVersion = originalIr,
                opsets = opsets,
                patched = false,
                error = e.localizedMessage ?: "Falha ao atualizar ir_version do arquivo ONNX."
            )
        }
    }

    fun parseMaxSupportedIrVersion(errorMessage: String?): Int? {
        if (errorMessage.isNullOrBlank()) return null
        val match = MAX_IR_REGEX.find(errorMessage) ?: return null
        return match.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..127 }
    }

    fun findUnsupportedDefaultOpset(
        results: List<OnnxCompatResult>,
        maxOpset: Int = SHERPA_MAX_ONNX_OPSET
    ): Pair<String, Long>? {
        for (res in results) {
            val bad = res.opsets.firstOrNull { op ->
                (op.domain.isEmpty() || op.domain == "ai.onnx") && op.version > maxOpset.toLong()
            }
            if (bad != null) return res.fileName to bad.version
        }
        return null
    }

    private fun readVarint(raf: RandomAccessFile): Long? {
        var result = 0L
        var shift = 0
        for (i in 0 until 10) {
            val b = raf.read()
            if (b < 0) return null
            result = result or ((b.toLong() and 0x7FL) shl shift)
            if ((b and 0x80) == 0) return result
            shift += 7
        }
        return null
    }

    private fun parseOpsetImport(bytes: ByteArray): OnnxOpsetImport? {
        var pos = 0
        var domain = ""
        var version: Long? = null
        while (pos < bytes.size) {
            val (tag, nextPos) = readVarintFromBytes(bytes, pos) ?: return null
            pos = nextPos
            if (tag == 0L) return null
            val fieldNumber = tag ushr 3
            val wireType = (tag and 0x07L).toInt()
            when (wireType) {
                WIRE_VARINT -> {
                    val (v, after) = readVarintFromBytes(bytes, pos) ?: return null
                    pos = after
                    if (fieldNumber == 2L) version = v
                }
                WIRE_LENGTH_DELIMITED -> {
                    val (len, after) = readVarintFromBytes(bytes, pos) ?: return null
                    pos = after
                    if (len < 0L || len > (bytes.size - pos).toLong()) return null
                    if (fieldNumber == 1L) {
                        domain = String(bytes, pos, len.toInt(), StandardCharsets.UTF_8)
                    }
                    pos += len.toInt()
                }
                WIRE_64BIT -> {
                    if (bytes.size - pos < 8) return null
                    pos += 8
                }
                WIRE_32BIT -> {
                    if (bytes.size - pos < 4) return null
                    pos += 4
                }
                else -> return null
            }
        }
        return version?.let { OnnxOpsetImport(domain = domain, version = it) }
    }

    private fun readVarintFromBytes(bytes: ByteArray, start: Int): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var pos = start
        for (i in 0 until 10) {
            if (pos >= bytes.size) return null
            val b = bytes[pos++].toInt() and 0xFF
            result = result or ((b.toLong() and 0x7FL) shl shift)
            if ((b and 0x80) == 0) return result to pos
            shift += 7
        }
        return null
    }
}
