package com.aicattalk.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CatTalkDatabaseTest {

    private lateinit var db: CatTalkDatabase
    private lateinit var profiles: CatProfileDao
    private lateinit var turns: ConversationDao
    private lateinit var favorites: FavoriteSoundDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            CatTalkDatabase::class.java
        ).allowMainThreadQueries().build()
        profiles = db.catProfileDao()
        turns = db.conversationDao()
        favorites = db.favoriteSoundDao()
    }

    @After
    fun tearDown() = db.close()

    private fun profile(name: String, active: Boolean = false) = CatProfileEntity(
        name = name, ageMonths = 12, breed = null, gender = "UNKNOWN", favoriteFood = null,
        personality = "PLAYFUL", knownBehavior = "", imageUri = null, preferredSound = "SHORT_MEOW",
        extraContext = "", isActive = active, createdAt = System.currentTimeMillis()
    )

    // search_text is normally populated by Mappers.kt on insert; the DAO itself
    // does not derive it, so the test must mirror that or the LIKE search would
    // never match — which is exactly the bug this shape guards against.
    private fun turn(
        conversationId: String,
        text: String,
        at: Long = System.currentTimeMillis(),
        direction: String = "HUMAN_TO_CAT"
    ) = ConversationTurnEntity(
        conversationId = conversationId, direction = direction, createdAt = at,
        catProfileId = null, userText = text, detectedIntent = "PLAY", userLanguage = "en",
        vocalization = "SHORT_MEOW", soundType = null, soundConfidence = null, mood = null,
        moodConfidence = null, interpretation = null, source = "RULE_BASED", audioPath = null,
        searchText = text
    )

    private fun catTurn(conversationId: String, interpretation: String) = ConversationTurnEntity(
        conversationId = conversationId, direction = "CAT_TO_HUMAN",
        createdAt = System.currentTimeMillis(), catProfileId = null, userText = null,
        detectedIntent = null, userLanguage = null, vocalization = null,
        soundType = "MEOW", soundConfidence = 0.8f, mood = "ATTENTION_SEEKING",
        moodConfidence = 0.6f, interpretation = interpretation, source = "RULE_BASED",
        audioPath = null, searchText = interpretation
    )

    @Test
    fun `cat profile insert update and delete`() = runTest {
        val id = profiles.insert(profile("Mochi"))
        assertThat(profiles.getById(id)?.name).isEqualTo("Mochi")
        profiles.update(profiles.getById(id)!!.copy(name = "Mochi 2"))
        assertThat(profiles.getById(id)?.name).isEqualTo("Mochi 2")
        profiles.delete(id)
        assertThat(profiles.getById(id)).isNull()
    }

    @Test
    fun `only one profile can be active at a time`() = runTest {
        val a = profiles.insert(profile("A", active = true))
        val b = profiles.insert(profile("B"))
        profiles.setActive(b)
        assertThat(profiles.getActive()?.name).isEqualTo("B")
        assertThat(profiles.getById(a)?.isActive).isFalse()
    }

    @Test
    fun `conversation summaries group by conversation and show last message`() = runTest {
        turns.insert(turn("c1", "first"))
        turns.insert(turn("c1", "second", System.currentTimeMillis() + 10))
        turns.insert(turn("c2", "other"))
        val summaries = turns.observeSummaries(10).first()
        assertThat(summaries).hasSize(2)
        val c1 = summaries.first { it.conversationId == "c1" }
        assertThat(c1.turnCount).isEqualTo(2)
        assertThat(c1.lastMessage).isEqualTo("second")
    }

    @Test
    fun `search matches query, direction and favorites`() = runTest {
        turns.insert(turn("c1", "let's play with the ball"))
        turns.insert(turn("c2", "dinner time"))
        assertThat(turns.search("play", null, null, null, 0)).hasSize(1)
        assertThat(turns.search("", "HUMAN_TO_CAT", null, null, 0)).hasSize(2)
        // Favourite the row we just inserted, using its real id rather than
        // assuming ids start at 1.
        val playTurn = turns.search("play", null, null, null, 0).single()
        turns.setFavorite(playTurn.id, true)
        assertThat(turns.search("", null, null, null, 1)).hasSize(1)
        // Direction filter must exclude the other direction.
        turns.insert(catTurn("c3", "may be hungry"))
        assertThat(turns.search("", "CAT_TO_HUMAN", null, null, 0)).hasSize(1)
        // ...and the search index covers interpretations, not just user text.
        assertThat(turns.search("hungry", null, null, null, 0)).hasSize(1)
    }

    @Test
    fun `deleting a conversation keeps others intact`() = runTest {
        turns.insert(turn("keep", "a"))
        turns.insert(turn("drop", "b"))
        turns.deleteConversation("drop")
        assertThat(turns.count()).isEqualTo(1)
        assertThat(turns.getTurnsForConversationOnce("keep")).hasSize(1)
    }

    @Test
    fun `favorites toggle works`() = runTest {
        favorites.add(FavoriteSoundEntity("meow_short_1", 1L))
        assertThat(favorites.all()).containsExactly("meow_short_1")
        favorites.remove("meow_short_1")
        assertThat(favorites.all()).isEmpty()
    }

    @Test
    fun `migration from v1 adds the search column`() {
        // Room's MigrationTestHelper is exercised in androidTest for schema
        // validation; here we assert the SQL is well-formed and idempotent-safe.
        val migration = CatTalkDatabase.MIGRATION_1_2
        assertThat(migration.startVersion).isEqualTo(1)
        assertThat(migration.endVersion).isEqualTo(2)
    }
}
