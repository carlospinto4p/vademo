package com.cpinto.vademo.kb

import java.io.File
import java.nio.file.Files
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class KnowledgeBaseTest {

    @TempDir
    lateinit var root: File

    private fun note(path: String, title: String? = null) {
        val file = File(root, path)
        file.parentFile!!.mkdirs()
        file.writeText(
            if (title ==
                null
            ) {
                "# no frontmatter"
            } else {
                "---\ntitle: $title\ntype: question\nstatus: draft\n---\nbody"
            }
        )
    }

    @Test
    fun `folders skip hidden directories and templates`() {
        note("ideas/ideas.md", "Ideas")
        note("markets/markets.md", "Markets")
        note("templates/idea.md", "Template")
        note(".claude/rules/x.md", "Rule")
        val kb = KnowledgeBase(root)
        assertEquals(listOf("ideas", "markets"), kb.foldersIn(root).map { it.name })
    }

    @Test
    fun `notes list the hub first then by title`() {
        note("ideas/ideas.md", "Ideas")
        note("ideas/zebra.md", "Another idea")
        note("ideas/apple.md", "Zoo idea")
        val names = KnowledgeBase(root).notesIn(File(root, "ideas")).map { it.name }
        assertEquals(listOf("ideas", "zebra", "apple"), names)
    }

    @Test
    fun `a note without a title falls back to its file name`() {
        note("ideas/untitled-thing.md")
        assertEquals(
            "untitled-thing",
            KnowledgeBase(root).notesIn(File(root, "ideas")).single().title
        )
    }

    @Test
    fun `resolve finds a note in any folder`() {
        note("sources/src-report.md", "Report")
        assertEquals(File(root, "sources/src-report.md"), KnowledgeBase(root).resolve("src-report"))
    }

    @Test
    fun `resolve ignores templates`() {
        note("templates/idea.md", "Template")
        assertNull(KnowledgeBase(root).resolve("idea"))
    }

    @Test
    fun `noteAt takes a path from the root or a bare note name`() {
        note("consensus/raft.md", "Raft")
        val kb = KnowledgeBase(root)
        val raft = File(root, "consensus/raft.md")
        assertEquals(raft, kb.noteAt("consensus/raft.md"))
        assertEquals(raft, kb.noteAt("./consensus/raft.md"))
        assertEquals(raft, kb.noteAt("raft.md"))
        assertEquals(raft, kb.noteAt("raft"))
    }

    @Test
    fun `noteAt looks a bare name up in the notes it is given, and only a bare name`() {
        note("consensus/raft.md", "Raft")
        val kb = KnowledgeBase(root)
        val raft = File(root, "consensus/raft.md")
        var walks = 0
        val notes = {
            walks++
            mapOf("paxos" to raft)
        }
        assertEquals(raft, kb.noteAt("paxos", notes))
        assertEquals(raft, kb.noteAt("paxos.md", notes))
        assertEquals(raft, kb.noteAt("consensus/raft.md", notes))
        assertNull(kb.noteAt("other/paxos.md", notes))
        assertEquals(2, walks)
    }

    @Test
    fun `noteAt names nothing for other files, missing notes or paths outside`() {
        note("consensus/raft.md", "Raft")
        File(root, "scripts").mkdirs()
        File(root, "scripts/run.py").writeText("")
        val kb = KnowledgeBase(root)
        assertNull(kb.noteAt("scripts/run.py"))
        assertNull(kb.noteAt("other/raft.md"))
    }

    @Test
    fun `noteAt names nothing outside the knowledge base, even a note that exists there`() {
        val kb = KnowledgeBase(File(root, "kb").apply { mkdirs() })
        File(root, "outside.md").writeText("---\ntitle: Outside\n---\nbody")
        assertNull(kb.noteAt("../outside.md"))
    }

    @Test
    fun `diagramFile is a json file in the diagrams folder`() {
        assertEquals(
            File(root, ".graphs/price-to-model.json"),
            KnowledgeBase(root).diagramFile("price-to-model")
        )
    }

    @Test
    fun `diagramFile refuses names that would leave the diagrams folder`() {
        val kb = KnowledgeBase(root)
        for (name in listOf("../secret", "../../files/settings", "a/b", "..\\x", "", " ")) {
            assertNull(kb.diagramFile(name), name)
        }
    }

    /** A folder outside the knowledge base, standing in for the app's private files. */
    @TempDir
    lateinit var elsewhere: File

    private fun outside(): File = elsewhere.apply {
        File(this, "secret.md").writeText("---\ntitle: Secret\n---\ntoken")
        File(this, "secret.json").writeText("""{"nodes":[]}""")
    }

    private fun link(path: String, target: File) {
        File(root, path).parentFile!!.mkdirs()
        Files.createSymbolicLink(File(root, path).toPath(), target.toPath())
    }

    @Test
    fun `a note linked to a file outside is never listed or found`() {
        note("ideas/ideas.md", "Ideas")
        link("ideas/secret.md", File(outside(), "secret.md"))
        val kb = KnowledgeBase(root)
        assertEquals(listOf("ideas"), kb.notesIn(File(root, "ideas")).map { it.name })
        assertEquals(1, kb.foldersIn(root).single().noteCount)
        assertNull(kb.resolve("secret"))
        assertNull(kb.noteAt("ideas/secret.md"))
        assertThrows<IllegalArgumentException> { kb.fileAt("ideas/secret.md") }
    }

    @Test
    fun `a folder linked to one outside is never listed or walked`() {
        note("ideas/ideas.md", "Ideas")
        link("elsewhere", outside())
        val kb = KnowledgeBase(root)
        assertEquals(listOf("ideas"), kb.foldersIn(root).map { it.name })
        assertNull(kb.resolve("secret"))
    }

    @Test
    fun `an index linked to a file outside is not the index`() {
        link("index.md", File(outside(), "secret.md"))
        assertNull(KnowledgeBase(root).index)
    }

    @Test
    fun `a diagram linked to a file outside is not opened`() {
        link(".graphs/secret.json", File(outside(), "secret.json"))
        assertNull(KnowledgeBase(root).diagramFile("secret"))
        assertEquals(emptyList<DiagramFile>(), diagramsIn(root))
    }

    @Test
    fun `fileAt refuses a path out of the knowledge base`() {
        assertThrows<IllegalArgumentException> { KnowledgeBase(root).fileAt("../outside.md") }
    }

    @Test
    fun `a link that stays inside the knowledge base still works`() {
        note("ideas/ideas.md", "Ideas")
        link("ideas/alias.md", File(root, "ideas/ideas.md"))
        assertEquals(
            listOf("ideas", "alias"),
            KnowledgeBase(root).notesIn(File(root, "ideas")).map { it.name }
        )
    }

    @Test
    fun `fileAt gives the file at a path inside the knowledge base`() {
        note("ideas/orchard.md", "Orchard")
        val kb = KnowledgeBase(root)
        assertEquals(File(root, "ideas/orchard.md"), kb.fileAt("ideas/orchard.md"))
        // A ../ that comes back inside is still inside.
        assertEquals(
            File(root, "ideas/../ideas/orchard.md"),
            kb.fileAt("ideas/../ideas/orchard.md")
        )
    }

    @Test
    fun `folders inside a topic folder are listed with their note counts`() {
        note("ideas/ideas.md", "Ideas")
        note("ideas/markets/a.md", "A")
        note("ideas/markets/b.md", "B")
        note("ideas/archive/old.md", "Old")
        note("ideas/.hidden/x.md", "Hidden")
        val folders = KnowledgeBase(root).foldersIn(File(root, "ideas"))
        assertEquals(
            listOf("archive" to 1, "markets" to 2),
            folders.map { it.name to it.noteCount }
        )
    }

    @Test
    fun `two folders holding the same note name resolve to one of them`() {
        // The layout keeps names unique; when a repository breaks that, one is found, not an error.
        note("ideas/raft.md", "Raft idea")
        note("consensus/raft.md", "Raft")
        val kb = KnowledgeBase(root)
        val both = setOf(File(root, "ideas/raft.md"), File(root, "consensus/raft.md"))
        assertTrue(kb.resolve("raft") in both)
        assertEquals(kb.resolve("raft"), kb.allNotes().getValue("raft"))
        assertEquals(setOf("raft"), kb.allNotes().keys)
    }

    @Test
    fun `relative paths use forward slashes`() {
        note("ideas/orchard.md", "Orchard")
        val kb = KnowledgeBase(root)
        assertEquals("ideas/orchard.md", kb.relativePath(File(root, "ideas/orchard.md")))
    }
}
