import com.adamglin.markdown_core.MdastNode
import com.adamglin.markdown_core.MdastToIntellijAst
import com.adamglin.markdown_core.markdownCoreParseToAstJson
import kotlinx.serialization.json.Json
import org.intellij.markdown.flavours.commonmark.CommonMarkFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import kotlin.test.Test
import kotlin.time.measureTime

class markdownParseTimeTest {
    @Test
    fun `jetbrains count 1`() {
        repeat(20){
            val flavour = CommonMarkFlavourDescriptor()
            val parsedTree = MarkdownParser(flavour).buildMarkdownTreeFromString(markdown)
        }
        measureTime {
            val flavour = CommonMarkFlavourDescriptor()
            val parsedTree = MarkdownParser(flavour).buildMarkdownTreeFromString(markdown)
        }.also { println("jetbrains Total time: $it") }
    }

    @Test
    fun `jetbrains count 20`() {
        measureTime {
            repeat(20) {
                val flavour = CommonMarkFlavourDescriptor()
                val parsedTree = MarkdownParser(flavour).buildMarkdownTreeFromString(markdown)
            }
        }.also { println("jetbrains Total 20 time: $it") }
    }

    @Test
    fun `markdown-core count 1`() {
        repeat(20) {
            val json = markdownCoreParseToAstJson(markdown)
            val format = Json { ignoreUnknownKeys = true }
            val rootMdast = format.decodeFromString<MdastNode>(json)
            MdastToIntellijAst.convert(rootMdast, useGfm = true)
        }
        measureTime {
            val json = markdownCoreParseToAstJson(markdown)
            val format = Json { ignoreUnknownKeys = true }
            val rootMdast = format.decodeFromString<MdastNode>(json)
            MdastToIntellijAst.convert(rootMdast, useGfm = true)
        }.also { println("markdown-core Total time: $it") }
    }

    @Test
    fun `markdown-core count 20`() {
        measureTime {
            repeat(20) {
                val json = markdownCoreParseToAstJson(markdown)
                val format = Json { ignoreUnknownKeys = true }
                val rootMdast = format.decodeFromString<MdastNode>(json)
                MdastToIntellijAst.convert(rootMdast, useGfm = true)
            }
        }.also { println("markdown-core Total 20 time: $it") }
    }

}