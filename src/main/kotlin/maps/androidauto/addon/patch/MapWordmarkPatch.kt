package maps.androidauto.addon.patch

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

private fun transparentPng(width: Int, height: Int): ByteArray {
    val bytes = ByteArrayOutputStream()
    val out = DataOutputStream(bytes)
    out.writeLong(0x89504e470d0a1a0aUL.toLong())

    fun chunk(name: String, payload: ByteArray) {
        val type = name.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply { update(type); update(payload) }
        out.writeInt(payload.size)
        out.write(type)
        out.write(payload)
        out.writeInt(crc.value.toInt())
    }

    chunk("IHDR", ByteBuffer.allocate(13).putInt(width).putInt(height)
        .put(byteArrayOf(8, 6, 0, 0, 0)).array())
    val compressed = ByteArrayOutputStream()
    DeflaterOutputStream(compressed).use { it.write(ByteArray((width * 4 + 1) * height)) }
    chunk("IDAT", compressed.toByteArray())
    chunk("IEND", byteArrayOf())
    return bytes.toByteArray()
}

@Suppress("unused")
val mapWordmarkPatch = resourcePatch(
    name = "Hide Google Maps corner logo",
    description = "Hides the map-corner Google Maps wordmark on the phone and Android Auto.",
    default = false,
) {
    compatibleWith(mapsCompatibility)

    finalize {
        val rawWordmarks = listOf(
            Triple("watermark_ambient_day", "Wf8", 172 to 64),
            Triple("watermark_ambient_night", "kc_", 172 to 64),
            Triple("watermark_color", "-kf", 86 to 32),
            Triple("watermark_night", "Txh", 86 to 32),
            Triple("watermark_satellite", "qwq", 86 to 32),
        )
        for ((name, bundledName, size) in rawWordmarks) {
            val file = listOf("res/raw/$name.svg", "res/$bundledName.svg")
                .map { get(it) }.firstOrNull { it.isFile }
                ?: throw PatchException("Map wordmark asset missing: $name")
            val (width, height) = size
            // Keep a valid SVG and its original dimensions for Maps' image loader.
            file.writeText(
                """<svg xmlns="http://www.w3.org/2000/svg" width="${width}px" height="${height}px" viewBox="0 0 $width $height"><rect width="$width" height="$height" fill="none"/></svg>""",
            )
        }

        for ((name, bundledName) in listOf("dark" to "PQ_", "light" to "3SU")) {
            val paths = listOf("res/drawable/brand_watermark_$name.xml", "res/$bundledName.xml")
            val file = paths.firstOrNull { get(it).isFile }
                ?: throw PatchException("Map wordmark vector missing: $name")
            val themeVector = "res/drawable-mcc9999/brand_watermark_$name.xml"
            for (path in listOf(file, themeVector).distinct().filter { get(it).isFile }) {
                document(path).use { xml ->
                    val vector = xml.documentElement
                    if (vector.tagName != "vector") throw PatchException("Unexpected map wordmark vector: $name")
                    vector.setAttributeNS("http://schemas.android.com/apk/res/android", "android:alpha", "0")
                }
            }

            for (density in listOf("ldpi", "mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")) {
                val raster = get("res/drawable-$density/google_maps_watermark_logo_$name.png")
                if (!raster.isFile) continue
                val original = raster.readBytes()
                if (original.size < 24 || ByteBuffer.wrap(original).long != 0x89504e470d0a1a0aUL.toLong()) {
                    throw PatchException("Map wordmark bitmap changed: $density/$name")
                }
                val header = ByteBuffer.wrap(original, 16, 8)
                val width = header.int
                val height = header.int
                if (width !in 1..1024 || height !in 1..256) throw PatchException("Unexpected map wordmark dimensions.")
                raster.writeBytes(transparentPng(width, height))
            }
        }
    }
}
