package com.companion2.demo

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/**
 * In-memory database with persistence: everything is saved to SharedPreferences as JSON on
 * every write and loaded back on app start, so characters and memories survive restarts.
 */
object CompanionDatabase {
    private val characters = mutableListOf<Character>()
    private val memories = mutableListOf<Memory>()
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences("companion_demo", Context.MODE_PRIVATE)
        load()
        if (characters.isEmpty()) {
            addCharacter(Character("1", "Alex", "Friendly and curious companion", android.R.drawable.ic_dialog_info))
            addCharacter(Character("2", "Sam", "Wise and thoughtful companion", android.R.drawable.ic_dialog_info))
        }
    }

    fun addCharacter(character: Character) {
        characters.add(character)
        persist()
    }

    fun getCharacters(): List<Character> = characters.toList()

    fun getCharacter(id: String): Character? = characters.firstOrNull { it.id == id }

    fun addMemory(memory: Memory) {
        memories.add(memory)
        persist()
    }

    fun getMemories(characterId: String): List<Memory> =
        memories.filter { it.characterId == characterId }

    private fun load() {
        val p = prefs ?: return
        runCatching {
            JSONArray(p.getString("characters", "[]")).let { arr ->
                characters.clear()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    characters.add(
                        Character(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            description = o.getString("description"),
                            imageRes = o.getInt("imageRes"),
                        )
                    )
                }
            }
            JSONArray(p.getString("memories", "[]")).let { arr ->
                memories.clear()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    memories.add(
                        Memory(
                            characterId = o.getString("characterId"),
                            timestamp = o.getLong("timestamp"),
                            message = o.getString("message"),
                            isUser = o.getBoolean("isUser"),
                        )
                    )
                }
            }
        }
    }

    private fun persist() {
        val p = prefs ?: return
        val chars = JSONArray()
        characters.forEach { c ->
            chars.put(
                org.json.JSONObject()
                    .put("id", c.id)
                    .put("name", c.name)
                    .put("description", c.description)
                    .put("imageRes", c.imageRes)
            )
        }
        val mems = JSONArray()
        memories.forEach { m ->
            mems.put(
                org.json.JSONObject()
                    .put("characterId", m.characterId)
                    .put("timestamp", m.timestamp)
                    .put("message", m.message)
                    .put("isUser", m.isUser)
            )
        }
        p.edit()
            .putString("characters", chars.toString())
            .putString("memories", mems.toString())
            .apply()
    }
}
