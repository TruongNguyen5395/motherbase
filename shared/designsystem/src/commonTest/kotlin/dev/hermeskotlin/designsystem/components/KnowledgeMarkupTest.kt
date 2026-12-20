package dev.hermeskotlin.designsystem.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KnowledgeMarkupTest {

    private fun callouts(text: String) = Callouts.split(text).filterIsInstance<Callouts.Part.Callout>()

    @Test
    fun aCalloutTakesItsTitleAndTheQuotedLinesAfterIt() {
        val parts = Callouts.split("Before\n\n> [!important] Read this\n> first line\n> second line\n\nAfter")
        assertEquals(3, parts.size)
        assertEquals(Callouts.Part.Text("Before"), parts[0])
        assertEquals(Callouts.Part.Callout(CalloutKind.Important, "Read this", "first line\nsecond line"), parts[1])
        assertEquals(Callouts.Part.Text("\nAfter"), parts[2])
    }

    @Test
    fun everyKindSeenInTheDataIsKnown() {
        for (kind in listOf("important", "tip", "note", "warning", "contradiction", "info", "example", "quote")) {
            assertEquals(1, callouts("> [!$kind] T\n> body").size, kind)
        }
        // Case doesn't matter and GitHub's names work.
        assertEquals(CalloutKind.Warning, callouts("> [!CAUTION]\n> x").single().kind)
        assertEquals(CalloutKind.Tip, callouts("> [!Tip]- Folded").single().kind)
    }

    @Test
    fun anEmptyCalloutIsJustItsTitle() {
        val callout = callouts("> [!tip] Only a title").single()
        assertEquals("Only a title", callout.title)
        assertEquals("", callout.body)
        assertEquals("", callouts("> [!note]").single().title)
    }

    @Test
    fun anUnknownKindStaysAPlainQuote() {
        val parts = Callouts.split("> [!mystery] Hello\n> there")
        assertEquals(listOf(Callouts.Part.Text("> Hello\n> there")), parts)
    }

    @Test
    fun aNestedQuoteStaysInsideTheCallout() {
        val callout = callouts("> [!note] Outer\n> text\n> > inner quote\n> > more").single()
        assertEquals("text\n> inner quote\n> more", callout.body)
        val nested = callouts("> [!note] Outer\n> > [!tip] Inner\n> > deep").single()
        assertEquals("> [!tip] Inner\n> deep", nested.body)
        assertEquals(CalloutKind.Tip, callouts(nested.body).single().kind)
    }

    @Test
    fun aCalloutEndsAtTheFirstLineThatIsNotQuoted() {
        val parts = Callouts.split("> [!tip] A\n> one\ntwo\n> [!warning] B\n> three")
        assertEquals(3, parts.size)
        assertEquals("one", (parts[0] as Callouts.Part.Callout).body)
        assertEquals(Callouts.Part.Text("two"), parts[1])
        assertEquals("three", (parts[2] as Callouts.Part.Callout).body)
    }

    @Test
    fun aCalloutInsideACodeFenceIsCode() {
        val text = "```markdown\n> [!tip] Not a callout\n> body\n```"
        assertEquals(listOf(Callouts.Part.Text(text)), Callouts.split(text))
        val indented = "Intro\n\n    > [!tip] still code\n"
        assertTrue(callouts(indented).isEmpty())
    }

    @Test
    fun crlfLineEndsWork() {
        val callout = callouts("> [!info] Title\r\n> one\r\n> two\r\n").single()
        assertEquals("Title", callout.title)
        assertEquals("one\ntwo", callout.body)
    }

    @Test
    fun veryLongWordsAndEmptyTextDoNotBreakIt() {
        val word = "x".repeat(50_000)
        assertEquals(word, callouts("> [!note] $word\n> $word").single().title)
        assertEquals(listOf(Callouts.Part.Text("")), Callouts.split(""))
        assertEquals(listOf(Callouts.Part.Text("no markers here")), Callouts.split("no markers here"))
        // A marker with no quote line before it is just text.
        assertEquals(listOf(Callouts.Part.Text("[!tip] loose")), Callouts.split("[!tip] loose"))
    }

    @Test
    fun wikilinksBecomeTappableLinksWithAHandler() {
        assertEquals("See [a-note](kn-note:a-note).", WikiLinks.prepare("See [[a-note]].", linked = true))
        assertEquals("[the text](kn-note:a-note)", WikiLinks.prepare("[[a-note|the text]]", linked = true))
        assertEquals("[A Title](kn-note:a-note)", WikiLinks.prepare("[[a-note]]", linked = true, titles = mapOf("a-note" to "A Title")))
        assertEquals("[a-note](kn-note:a-note)", WikiLinks.prepare("[[a-note#Heading]]", linked = true))
    }

    @Test
    fun wikilinksReadAsPlainTextWithoutOne() {
        assertEquals("See a-note and the text.", WikiLinks.prepare("See [[a-note]] and [[a-note|the text]].", linked = false))
        assertEquals("Title", WikiLinks.prepare("[[a-note]]", linked = false, titles = mapOf("a-note" to "Title")))
    }

    @Test
    fun aBracketedLinkIsNotAWikilink() {
        val text = "As shown [[1]](https://example.com/a) and [[2]]: https://example.com/b."
        assertEquals(text, WikiLinks.prepare(text, linked = true))
        assertEquals(text, WikiLinks.prepare(text, linked = false))
    }

    @Test
    fun wikilinksInCodeAreLeftAlone() {
        val text = "`[[a]]` and\n```\n[[b]]\n```\n[[c]]"
        assertEquals("`[[a]]` and\n```\n[[b]]\n```\n[[c]]".replace("[[c]]", "[c](kn-note:c)"), WikiLinks.prepare(text, linked = true))
    }

    @Test
    fun oddWikilinksDoNotBreak() {
        for (text in listOf("[[]]", "[[ ]]", "[[a", "a]]", "[[a]", "![[embedded.png]]", "[[|alias]]", "[[a\nb]]", "[[[x]]]")) {
            WikiLinks.prepare(text, linked = true)
            WikiLinks.prepare(text, linked = false)
        }
        assertEquals("![[embedded.png]]", WikiLinks.prepare("![[embedded.png]]", linked = true))
        assertEquals("a]]", WikiLinks.prepare("a]]", linked = true))
        // Brackets in the shown text are not a wikilink at all.
        assertEquals("[[s|a[1]]]", WikiLinks.prepare("[[s|a[1]]]", linked = true))
    }

    @Test
    fun theSlugComesBackFromItsLink() {
        assertEquals("a-note", WikiLinks.slug("kn-note:a-note"))
        assertEquals("tiếng-việt", WikiLinks.slug(WikiLinks.prepare("[[tiếng-việt]]", linked = true).substringAfter("](").removeSuffix(")")))
        assertNull(WikiLinks.slug("https://example.com"))
        assertNull(WikiLinks.slug("kn-note:"))
    }

    @Test
    fun mathStillTypesetsNextToWikilinks() {
        val prepared = MathMarkup.prepare(WikiLinks.prepare("Energy ${'$'}E = mc^2${'$'} per [[physics]]", linked = true))
        assertTrue("herald-math:i:" in prepared, prepared)
        assertTrue("(kn-note:physics)" in prepared, prepared)
    }
}
