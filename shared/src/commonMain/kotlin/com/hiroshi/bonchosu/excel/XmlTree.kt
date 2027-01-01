package com.hiroshi.bonchosu.excel

import nl.adaptivity.xmlutil.EventType
import nl.adaptivity.xmlutil.ExperimentalXmlUtilApi
import nl.adaptivity.xmlutil.XmlUtilInternal
import nl.adaptivity.xmlutil.core.KtXmlReader
import nl.adaptivity.xmlutil.core.impl.multiplatform.StringReader

/** One element of a parsed XML part, with namespace prefixes dropped from its name. */
internal class XmlElement(val name: String) {
    private class Attribute(val prefix: String, val name: String, val value: String)

    private val attributes = ArrayList<Attribute>()
    private val content = ArrayList<Any>() // XmlElement or String
    val children: List<XmlElement> get() = content.filterIsInstance<XmlElement>()

    /** All the text inside, however deeply. */
    val text: String get() = content.joinToString("") { if (it is XmlElement) it.text else it as String }

    /** An attribute without a prefix, or "" when missing. */
    fun attr(name: String): String = attributes.firstOrNull { it.prefix.isEmpty() && it.name == name }?.value.orEmpty()

    /** An attribute by local name, a prefixed one (r:id, x:id…) first. */
    fun anyAttr(name: String): String = attributes.firstOrNull { it.prefix.isNotEmpty() && it.name == name }?.value ?: attr(name)

    fun children(name: String): List<XmlElement> = children.filter { it.name == name }

    fun firstDescendant(name: String): XmlElement? {
        for (child in children) {
            if (child.name == name) return child
            child.firstDescendant(name)?.let { return it }
        }
        return null
    }

    companion object {
        /** The root element. DTDs are refused: a spreadsheet never needs one, and they're how XML files attack readers. */
        @OptIn(ExperimentalXmlUtilApi::class, XmlUtilInternal::class)
        fun parse(bytes: ByteArray): XmlElement = try {
            val reader = KtXmlReader(StringReader(decode(bytes)))
            var root: XmlElement? = null
            val open = ArrayList<XmlElement>()
            while (reader.hasNext()) {
                when (reader.next()) {
                    EventType.DOCDECL -> throw XlsxFormatException("broken file: DTD not allowed")
                    EventType.START_ELEMENT -> {
                        val element = XmlElement(reader.localName)
                        for (i in 0 until reader.attributeCount) {
                            element.attributes.add(Attribute(reader.getAttributePrefix(i), reader.getAttributeLocalName(i), reader.getAttributeValue(i)))
                        }
                        open.lastOrNull()?.content?.add(element) ?: run { root = element }
                        open.add(element)
                    }
                    EventType.END_ELEMENT -> open.removeAt(open.lastIndex)
                    EventType.TEXT, EventType.CDSECT, EventType.ENTITY_REF, EventType.IGNORABLE_WHITESPACE ->
                        open.lastOrNull()?.content?.add(reader.text)
                    else -> Unit
                }
            }
            root?.takeIf { open.isEmpty() } ?: throw XlsxFormatException("broken file: incomplete XML")
        } catch (e: XlsxFormatException) {
            throw e
        } catch (e: Exception) {
            throw XlsxFormatException("broken file: ${e.message}")
        }

        /** UTF-8, or UTF-16 when it starts with that byte-order mark. */
        private fun decode(b: ByteArray): String {
            val utf16 = b.size >= 2 && ((b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) || (b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()))
            if (!utf16) return b.decodeToString().removePrefix("\uFEFF")
            val low = if (b[0] == 0xFF.toByte()) 0 else 1
            return CharArray((b.size - 2) / 2) { i ->
                val at = 2 + i * 2
                ((b[at + low].toInt() and 0xFF) or ((b[at + 1 - low].toInt() and 0xFF) shl 8)).toChar()
            }.concatToString()
        }
    }
}
