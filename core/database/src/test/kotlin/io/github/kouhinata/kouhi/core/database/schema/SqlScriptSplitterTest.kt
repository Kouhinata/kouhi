package io.github.kouhinata.kouhi.core.database.schema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SqlScriptSplitterTest {
    @Test
    fun splitsStatementsAndDropsComments() {
        val script =
            """
            -- leading comment
            CREATE TABLE first (id INTEGER PRIMARY KEY, note TEXT);
            /* block comment; with a semicolon */
            CREATE INDEX first_note_idx ON first (note);
            """.trimIndent()

        val statements = SqlScriptSplitter.split(script)

        assertEquals(2, statements.size)
        assertTrue(statements[0].startsWith("CREATE TABLE first"))
        assertEquals("CREATE INDEX first_note_idx ON first (note)", statements[1])
    }

    @Test
    fun keepsSemicolonsAndCommentsInsideQuotedText() {
        val script =
            """
            CREATE TABLE sample (
                value TEXT DEFAULT 'a;b--not a comment';
                other TEXT DEFAULT 'it''s;fine'
            );
            CREATE TABLE "odd;name" (`col;name` TEXT);
            """.trimIndent()

        val statements = SqlScriptSplitter.split(script)

        assertEquals(2, statements.size)
        assertTrue(statements[0].contains("'a;b--not a comment'"))
        assertTrue(statements[0].contains("'it''s;fine'"))
        assertTrue(statements[1].contains("\"odd;name\""))
        assertTrue(statements[1].contains("`col;name`"))
    }

    @Test
    fun keepsTriggerBodyTogether() {
        val script =
            """
            CREATE TRIGGER item_touch AFTER UPDATE ON item
            BEGIN
                UPDATE item SET updated_at = CASE WHEN NEW.updated_at IS NULL THEN 1 ELSE NEW.updated_at END
                WHERE id = NEW.id;
                INSERT INTO setting (key, value) VALUES ('touched', 'yes');
            END;
            CREATE INDEX item_author_idx ON item (author);
            """.trimIndent()

        val statements = SqlScriptSplitter.split(script)

        assertEquals(2, statements.size)
        assertTrue(statements[0].startsWith("CREATE TRIGGER item_touch"))
        assertTrue(statements[0].contains("WHERE id = NEW.id;"))
        assertTrue(statements[0].trimEnd().endsWith("END"))
        assertEquals("CREATE INDEX item_author_idx ON item (author)", statements[1])
    }

    @Test
    fun handlesTemporaryTriggerWithoutTerminatingEarly() {
        val script =
            """
            CREATE TEMP TRIGGER temp_trigger AFTER INSERT ON item
            BEGIN
                SELECT 1;
                SELECT 2;
            END;
            SELECT 3;
            """.trimIndent()

        val statements = SqlScriptSplitter.split(script)

        assertEquals(2, statements.size)
        assertTrue(statements[0].contains("SELECT 1;"))
        assertTrue(statements[0].contains("SELECT 2;"))
        assertEquals("SELECT 3", statements[1])
    }

    @Test
    fun rejectsUnterminatedLiteralsAndComments() {
        expectThrows(IllegalArgumentException::class.java) {
            SqlScriptSplitter.split("SELECT 'unterminated")
        }
        expectThrows(IllegalArgumentException::class.java) {
            SqlScriptSplitter.split("SELECT 1 /* unterminated")
        }
        expectThrows(IllegalArgumentException::class.java) {
            SqlScriptSplitter.split("SELECT [unterminated")
        }
    }
}
