package dev.mint.ledger

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.*
import org.junit.Test

class SerializationDefaultsTest {
    @Test fun timeDependentDefaultsAreAlwaysEncoded() {
        val account = Account("Wallet", Kind.WALLET)
        val accountJson = Json.encodeToString(account)
        assertTrue(Json.parseToJsonElement(accountJson).jsonObject.containsKey("day"))
        assertEquals(account, Json.decodeFromString<Account>(accountJson))

        repeat(200) {
            val entry = Entry(account.id, Type.EXPENSE, 100, account.day, 0)
            val entryJson = Json.encodeToString(entry)
            assertTrue(Json.parseToJsonElement(entryJson).jsonObject.containsKey("recorded"))
            assertEquals(entry, Json.decodeFromString<Entry>(entryJson))

            val service = Service("Test", "Test", account.id)
            val serviceJson = Json.encodeToString(service)
            assertTrue(Json.parseToJsonElement(serviceJson).jsonObject.containsKey("since"))
            assertEquals(service, Json.decodeFromString<Service>(serviceJson))
        }
    }
}
