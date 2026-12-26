package com.dathaze.pocketpad.ui

import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.xml.sax.InputSource

class LanguageTest {
    private val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()

    private fun resources(folder: String): Map<String, List<String>> {
        val result = mutableMapOf<String, List<String>>()
        for (file in listOf("strings", "tuning", "appearance", "feedback")) {
            val xml = TestSources.read("res/$folder/$file.xml")
            val nodes = builder.parse(InputSource(StringReader(xml))).documentElement.childNodes
            for (i in 0 until nodes.length) {
                val node = nodes.item(i) as? Element ?: continue
                if (node.getAttribute("translatable") == "false") continue
                val key = node.getAttribute("name")
                val items = node.getElementsByTagName("item")
                val values = if (items.length == 0) listOf(node.textContent)
                    else (0 until items.length).map { items.item(it).textContent }
                assertTrue("Blank value: $key", values.all { it.isNotBlank() })
                assertTrue("Duplicate key: $key", result.put(key, values) == null)
            }
        }
        return result
    }

    @Test fun everyTranslatableEntryIsPresentInEnglish() {
        val defaults = resources("values")
        assertTrue(defaults.size > 200)
        assertEquals(defaults.keys, resources("values-en").keys)
    }

    @Test fun allFormattedValuesKeepTheirArgumentTypesAndIndices() {
        val en = resources("values-en")
        fun parameters(value: String) =
            Regex("""%[0-9]+[$][a-zA-Z]""").findAll(value).map { it.value }.toSet()
        for ((key, defaults) in resources("values")) {
            val needed = defaults.flatMap { parameters(it) }.toSet()
            for (translation in en.getValue(key)) assertEquals(key, needed, parameters(translation))
        }
    }

    @Test fun androidCanOfferBothAppLanguages() {
        val config = builder.parse(InputSource(StringReader(TestSources.read("res/xml/locales_config.xml"))))
        val locales = config.getElementsByTagName("locale")
        val languages = (0 until locales.length).map { (locales.item(it) as Element).getAttribute("android:name") }
        assertEquals(setOf("zh-CN", "en"), languages.toSet())
        assertTrue(TestSources.read("AndroidManifest.xml").contains("@xml/locales_config"))
    }
}
