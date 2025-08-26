import com.adamglin.markdown_core.MdastNode
import com.adamglin.markdown_core.MdastToIntellijAst
import com.adamglin.markdown_core.markdownCoreParseToAstJson
import kotlinx.serialization.json.Json
import kotlin.time.measureTime

val markdown = """
    ## Heading Title

    This is a paragraph with *emphasis*, **strong**, `inline code`, a [link](https://example.com "Example"), and an ![image](https://example.com/a.png "Alt").  
    Second line after a hard break.

    > This is a blockquote with a [link](https://example.org).
    > - Nested item 1
    > - Nested item 2

    - Unordered item A
    - Unordered item B

    1. Ordered item 1
    2. Ordered item 2

    ---

    ~~~js
    console.log("hello");
    ~~~
""".trimIndent()

fun main() {

}