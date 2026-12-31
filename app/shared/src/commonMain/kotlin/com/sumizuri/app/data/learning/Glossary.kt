package com.sumizuri.app.data.learning

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal val JsonElement?.value get() = (this as? JsonPrimitive)?.contentOrNull.orEmpty()

@Serializable
internal data class Mark(val start: Int, val end: Int, val style: String)

@Serializable
internal data class Formatting(val marks: List<Mark>, val images: List<String>, val content: JsonArray? = null)

// Convert structured content to text and a small set of native spans. No dictionary
// markup, scripts, external images or styles are executed by a browser.
internal class Glossary(items: JsonArray) {
    private val text = StringBuilder()
    private val marks = mutableListOf<Mark>()
    val images = mutableListOf<String>()
    val body: String
    val formatting: String

    init {
        for (item in items) {
            if (text.isNotEmpty()) line()
            render(item, 0)
        }
        body = text.toString().trimEnd()
        // Keep the original structure alongside native spans. Old entries decode with null content.
        formatting =
            if (items.size == 1 &&
                items.first() is JsonPrimitive
            ) {
                ""
            } else {
                Json.encodeToString(Formatting(marks, images, items))
            }
    }

    private fun line() {
        if (text.isNotEmpty() && text.last() != '\n') text.append('\n')
    }

    private fun render(node: JsonElement?, depth: Int) {
        require(depth < 50)
        when (node) {
            is JsonArray -> node.forEach { render(it, depth + 1) }

            is JsonObject -> {
                val tag = node["tag"].value.ifEmpty { node["type"].value }
                val style = node["style"] as? JsonObject
                if (tag in listOf("li", "div", "p", "tr", "ul", "ol")) line()
                if (tag == "li") text.append("• ")
                if (tag == "rt") text.append('（')
                val start = text.length
                when (tag) {
                    "br" -> text.append('\n')

                    "img", "image" -> {
                        val path = node["path"].value
                        if (images.size < 8 && path.isNotBlank()) images.add(path)
                        text.append(node["description"].value.ifBlank { node["title"].value.ifBlank { "▧" } })
                    }

                    else -> render(node["content"] ?: node["text"], depth + 1)
                }
                fun mark(kind: String) {
                    if (text.length > start) marks.add(Mark(start, text.length, kind))
                }
                if (tag in listOf("strong", "b", "th") || style?.get("fontWeight").value == "bold") mark("bold")
                if (tag in listOf("em", "i") || style?.get("fontStyle").value == "italic") mark("italic")
                if (tag == "a") mark("link")
                if (tag in listOf("rt", "small") ||
                    style?.get("fontSize").value in listOf("small", "65%", "80%")
                ) {
                    mark("small")
                }
                when (tag) {
                    "rt" -> text.append('）')
                    "td", "th" -> text.append("  ")
                    "li", "div", "p", "tr" -> line()
                }
            }

            else -> text.append(node.value)
        }
    }
}
