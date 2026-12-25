package com.jarvis.assistant.data

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Local AES-256-GCM encrypted backup & restore manager for Friday's brain
 * (memories, notes, tasks, custom skills, contact aliases, VIPs, and modes).
 * Uses only standard JDK javax.crypto (zero extra dependencies, minSdk 26 safe).
 */
object BrainBackupManager {

    private const val FORMAT_VERSION = 1
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 100_000
    private const val KEY_BITS = 256

    data class BrainBundle(
        val memories: List<Pair<String, String>>, // text, category
        val notes: List<String>,
        val tasks: List<Pair<String, String>>, // title, goal
        val aliases: List<Pair<String, String>>, // alias, target
        val vips: List<String>,
        val modes: List<JarvisModeStore.ModeProfile>
    )

    fun exportEncrypted(
        passphrase: String,
        memoryStore: JarvisMemoryStore,
        taskStore: JarvisTaskStore,
        contactStore: JarvisContactStore,
        modeStore: JarvisModeStore
    ): Result<String> {
        val bundle = BrainBundle(
            memories = memoryStore.getMemoryItems().map { it.text to it.category.key },
            notes = memoryStore.getNotes().map { it.text },
            tasks = taskStore.getTasks(includeDone = false).map { it.title to it.goal },
            aliases = contactStore.getAliases().map { it.alias to it.target },
            vips = contactStore.getVips(),
            modes = modeStore.getModes()
        )
        return encryptBundle(bundle, passphrase)
    }

    fun importEncrypted(
        envelopeJson: String,
        passphrase: String,
        memoryStore: JarvisMemoryStore,
        taskStore: JarvisTaskStore,
        contactStore: JarvisContactStore,
        modeStore: JarvisModeStore
    ): Result<String> {
        val bundle = decryptBundle(envelopeJson, passphrase).getOrElse {
            return Result.failure(it)
        }
        var count = 0
        bundle.memories.forEach { (text, cat) ->
            if (memoryStore.rememberFact(text, cat).isSuccess) count++
        }
        bundle.notes.forEach { note ->
            if (memoryStore.saveNote(note).isSuccess) count++
        }
        bundle.tasks.forEach { (title, goal) ->
            if (taskStore.addTask(title, goal).isSuccess) count++
        }
        bundle.aliases.forEach { (alias, target) ->
            if (contactStore.setAlias(alias, target).isSuccess) count++
        }
        bundle.vips.forEach { vip ->
            if (contactStore.addVip(vip).isSuccess) count++
        }
        bundle.modes.forEach { mode ->
            if (modeStore.saveMode(mode.name, mode.wifiSsid, mode.skillName, mode.focusEnabled).isSuccess) count++
        }
        return Result.success("Restored $count item(s) safely from encrypted backup.")
    }

    internal fun encryptBundle(bundle: BrainBundle, passphrase: String): Result<String> {
        if (passphrase.length < 6) {
            return Result.failure(IllegalArgumentException("Use a backup passphrase of at least 6 characters."))
        }
        return runCatching {
            val payload = serializeBundle(bundle).toByteArray(Charsets.UTF_8)
            val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
            val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
            val key = deriveKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            val encrypted = cipher.doFinal(payload)
            val encoder = Base64.getEncoder()
            JsonObject().apply {
                addProperty("format", "friday_brain_backup")
                addProperty("version", FORMAT_VERSION)
                addProperty("salt", encoder.encodeToString(salt))
                addProperty("iv", encoder.encodeToString(iv))
                addProperty("data", encoder.encodeToString(encrypted))
            }.toString()
        }
    }

    internal fun decryptBundle(envelopeJson: String, passphrase: String): Result<BrainBundle> {
        if (passphrase.isBlank()) {
            return Result.failure(IllegalArgumentException("Passphrase is required to restore backup."))
        }
        return runCatching {
            val root = JsonParser.parseString(envelopeJson).asJsonObject
            require(root.get("format")?.asString == "friday_brain_backup") {
                "Not a valid Friday encrypted backup file."
            }
            val decoder = Base64.getDecoder()
            val salt = decoder.decode(root.get("salt").asString)
            val iv = decoder.decode(root.get("iv").asString)
            val data = decoder.decode(root.get("data").asString)
            val key = deriveKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            val plain = String(cipher.doFinal(data), Charsets.UTF_8)
            deserializeBundle(plain)
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    internal fun serializeBundle(bundle: BrainBundle): String {
        val root = JsonObject()
        val memArr = JsonArray()
        bundle.memories.forEach { (text, cat) ->
            memArr.add(JsonObject().apply {
                addProperty("text", text)
                addProperty("category", cat)
            })
        }
        root.add("memories", memArr)

        val noteArr = JsonArray()
        bundle.notes.forEach { noteArr.add(it) }
        root.add("notes", noteArr)

        val taskArr = JsonArray()
        bundle.tasks.forEach { (title, goal) ->
            taskArr.add(JsonObject().apply {
                addProperty("title", title)
                addProperty("goal", goal)
            })
        }
        root.add("tasks", taskArr)

        val aliasArr = JsonArray()
        bundle.aliases.forEach { (alias, target) ->
            aliasArr.add(JsonObject().apply {
                addProperty("alias", alias)
                addProperty("target", target)
            })
        }
        root.add("aliases", aliasArr)

        val vipArr = JsonArray()
        bundle.vips.forEach { vipArr.add(it) }
        root.add("vips", vipArr)

        val modeArr = JsonArray()
        bundle.modes.forEach { m ->
            modeArr.add(JsonObject().apply {
                addProperty("name", m.name)
                addProperty("wifiSsid", m.wifiSsid)
                addProperty("skillName", m.skillName)
                addProperty("focusEnabled", m.focusEnabled)
            })
        }
        root.add("modes", modeArr)
        return root.toString()
    }

    internal fun deserializeBundle(json: String): BrainBundle {
        val root = JsonParser.parseString(json).asJsonObject
        val memories = root.getAsJsonArray("memories")?.mapNotNull { el ->
            runCatching {
                val o = el.asJsonObject
                o.get("text").asString to (o.get("category")?.asString ?: "general")
            }.getOrNull()
        }.orEmpty()
        val notes = root.getAsJsonArray("notes")?.mapNotNull { el ->
            runCatching { el.asString }.getOrNull()
        }.orEmpty()
        val tasks = root.getAsJsonArray("tasks")?.mapNotNull { el ->
            runCatching {
                val o = el.asJsonObject
                o.get("title").asString to (o.get("goal")?.asString.orEmpty())
            }.getOrNull()
        }.orEmpty()
        val aliases = root.getAsJsonArray("aliases")?.mapNotNull { el ->
            runCatching {
                val o = el.asJsonObject
                o.get("alias").asString to o.get("target").asString
            }.getOrNull()
        }.orEmpty()
        val vips = root.getAsJsonArray("vips")?.mapNotNull { el ->
            runCatching { el.asString }.getOrNull()
        }.orEmpty()
        val modes = root.getAsJsonArray("modes")?.mapNotNull { el ->
            runCatching {
                val o = el.asJsonObject
                JarvisModeStore.ModeProfile(
                    name = o.get("name").asString,
                    wifiSsid = o.get("wifiSsid")?.asString.orEmpty(),
                    skillName = o.get("skillName")?.asString.orEmpty(),
                    focusEnabled = o.get("focusEnabled")?.asBoolean ?: false
                )
            }.getOrNull()
        }.orEmpty()
        return BrainBundle(memories, notes, tasks, aliases, vips, modes)
    }
}
