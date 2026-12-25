package com.indiematrix.swipepurge

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SchemaGuardTest {

    @Test
    fun roomV5Schema_containsExpectedColumnsAndVersion() {
        val candidates = listOf(
            File("schemas/com.indiematrix.swipepurge.data.MediaIndexDatabase/5.json"),
            File("app/schemas/com.indiematrix.swipepurge.data.MediaIndexDatabase/5.json")
        )
        val schemaFile = candidates.firstOrNull { it.exists() }
            ?: error("Room v5 schema JSON not found in ${candidates.map { it.path }}")
        val text = schemaFile.readText(Charsets.UTF_8)

        assertTrue("Expected version 5 in schema JSON", text.contains("\"version\": 5"))
        assertTrue("Expected faceSharpness column", text.contains("\"fieldPath\": \"faceSharpness\""))
        assertTrue("Expected facePosePenalty column", text.contains("\"fieldPath\": \"facePosePenalty\""))
        assertTrue("Expected systemTrashedAtMs column", text.contains("\"fieldPath\": \"systemTrashedAtMs\""))
    }
}
