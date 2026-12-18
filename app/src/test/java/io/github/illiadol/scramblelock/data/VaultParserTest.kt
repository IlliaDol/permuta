package io.github.illiadol.scramblelock.data

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultParserTest {
    private val vault153Json = """
        {
          "version": 3,
          "locks": [
            {
              "id": "admin-1",
              "name": "Owner code",
              "charset": "0123456789",
              "length": 6,
              "preset": "DIGITS",
              "keypadMode": "AUTO_EVERY_ATTEMPT",
              "layout": "0123456789",
              "salt": "MDEyMzQ1Njc4OWFiY2RlZg==",
              "hash": "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
              "iterations": 600000,
              "kdfVersion": 2,
              "admin": true
            },
            {
              "id": "lock-1",
              "name": "Messages",
              "charset": "0123456789",
              "length": 4,
              "preset": "DIGITS",
              "keypadMode": "AUTO_ON_OPEN",
              "layout": "0123456789",
              "salt": "MDEyMzQ1Njc4OWFiY2RlZg==",
              "hash": "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
              "iterations": 210000,
              "kdfVersion": 1,
              "admin": false
            }
          ],
          "assignments": {
            "com.example.messages": "lock-1"
          },
          "recoverySalt": "MDEyMzQ1Njc4OWFiY2RlZg==",
          "recoveryHash": "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
          "recoveryIterations": 600000
        }
    """.trimIndent()

    private fun mutate(block: (JSONObject) -> Unit): String {
        val root = JSONObject(vault153Json)
        block(root)
        return root.toString()
    }

    @Test
    fun oneFiveThreeVaultParses() {
        val parsed = VaultParser.parse(vault153Json)
        assertNotNull(parsed)
        parsed!!
        assertEquals(2, parsed.locks.size)
        val admin = parsed.locks.first { it.admin }
        assertEquals("admin-1", admin.id)
        assertEquals("Owner code", admin.name)
        assertEquals(6, admin.length)
        assertEquals(600_000, admin.iterations)
        assertEquals(2, admin.kdfVersion)
        val lock = parsed.locks.first { !it.admin }
        assertEquals("lock-1", lock.id)
        assertEquals("Messages", lock.name)
        assertEquals(4, lock.length)
        assertEquals(210_000, lock.iterations)
        assertEquals(1, lock.kdfVersion)
        assertEquals(KeypadMode.AUTO_EVERY_ATTEMPT, lock.keypadMode)
        assertEquals(mapOf("com.example.messages" to "lock-1"), parsed.assignments)
        assertEquals(0, parsed.failedAttempts.size)
        assertEquals("MDEyMzQ1Njc4OWFiY2RlZg==", parsed.recoverySalt)
        assertEquals("MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=", parsed.recoveryHash)
        assertEquals(600_000, parsed.recoveryIterations)
    }

    @Test
    fun currentFormatWithFailedAttemptsParses() {
        val json = mutate { root ->
            root.put(
                "failedAttempts",
                JSONArray().apply {
                    put(JSONObject().put("lockId", "lock-1").put("lockName", "Messages").put("timestamp", 1_700_000_000_000L))
                    put(JSONObject().put("lockId", "").put("lockName", "Ignored").put("timestamp", 1_700_000_000_001L))
                    put(JSONObject().put("lockId", "lock-1").put("lockName", "Zero time").put("timestamp", 0L))
                },
            )
        }
        val parsed = VaultParser.parse(json)
        assertNotNull(parsed)
        parsed!!
        assertEquals(1, parsed.failedAttempts.size)
        assertEquals("lock-1", parsed.failedAttempts[0].lockId)
        assertEquals("Messages", parsed.failedAttempts[0].lockName)
        assertEquals(1_700_000_000_000L, parsed.failedAttempts[0].timestamp)
    }

    @Test
    fun damagedLockEntryFailsClosed() {
        val missingHash = mutate { root ->
            root.getJSONArray("locks").getJSONObject(1).remove("hash")
        }
        assertNull(VaultParser.parse(missingHash))

        val badLength = mutate { root ->
            root.getJSONArray("locks").getJSONObject(1).put("length", 99)
        }
        assertNull(VaultParser.parse(badLength))

        val badBase64 = mutate { root ->
            root.getJSONArray("locks").getJSONObject(1).put("salt", "not base64!!")
        }
        assertNull(VaultParser.parse(badBase64))

        val badCharset = mutate { root ->
            root.getJSONArray("locks").getJSONObject(1).put("charset", "00")
        }
        assertNull(VaultParser.parse(badCharset))

        val badIterations = mutate { root ->
            root.getJSONArray("locks").getJSONObject(1).put("iterations", 0)
        }
        assertNull(VaultParser.parse(badIterations))
    }

    @Test
    fun assignmentsToAdminOrUnknownLockFailClosed() {
        val toAdmin = mutate { root ->
            root.getJSONObject("assignments").put("com.example.messages", "admin-1")
        }
        assertNull(VaultParser.parse(toAdmin))

        val toMissing = mutate { root ->
            root.getJSONObject("assignments").put("com.example.messages", "missing-lock")
        }
        assertNull(VaultParser.parse(toMissing))

        val blankPackage = mutate { root ->
            val assignments = root.getJSONObject("assignments")
            assignments.remove("com.example.messages")
            assignments.put("", "lock-1")
        }
        assertNull(VaultParser.parse(blankPackage))
    }

    @Test
    fun duplicateIdsAndTwoAdminsFailClosed() {
        val duplicate = mutate { root ->
            root.getJSONArray("locks").getJSONObject(1).put("id", "admin-1")
        }
        assertNull(VaultParser.parse(duplicate))

        val twoAdmins = mutate { root ->
            root.getJSONArray("locks").getJSONObject(1).put("admin", true)
        }
        assertNull(VaultParser.parse(twoAdmins))
    }

    @Test
    fun malformedOrIncompleteJsonFailsClosed() {
        assertNull(VaultParser.parse("not json"))
        assertNull(VaultParser.parse("{}"))
        assertNull(VaultParser.parse("""{"locks": []}"""))
        assertNull(VaultParser.parse("""{"locks": {}, "assignments": {}}"""))
        assertNull(VaultParser.parse("""{"locks": [1], "assignments": {}}"""))
    }

    @Test
    fun shuffleEveryKeyModeParses() {
        val json = mutate { root ->
            root.getJSONArray("locks").getJSONObject(1).put("keypadMode", "AUTO_EVERY_KEY")
        }
        val parsed = VaultParser.parse(json)
        assertNotNull(parsed)
        assertEquals(KeypadMode.AUTO_EVERY_KEY, parsed!!.locks.first { !it.admin }.keypadMode)
    }

    @Test
    fun recoveryVerifierIsDroppedWhenNoAdminLock() {
        val noAdmin = mutate { root ->
            root.getJSONArray("locks").getJSONObject(0).put("admin", false)
        }
        val parsed = VaultParser.parse(noAdmin)
        assertNotNull(parsed)
        assertTrue(parsed!!.locks.none { it.admin })
        assertNull(parsed.recoverySalt)
        assertNull(parsed.recoveryHash)
        assertEquals(600_000, parsed.recoveryIterations)
    }
}
