package com.flowsync.app.data

import android.content.Context
import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject

/**
 * Export / import of rules and destinations as a versioned JSON file.
 * Tokens and passwords are left out unless the user asks for them; message history is never exported.
 */
object Backup {
    private const val SCHEMA = 1
    private const val MAX_ITEMS = 500

    suspend fun export(context: Context, includeSecrets: Boolean): String {
        val db = AppDatabase.get(context)
        val settings = SettingsStore.get(context)
        val conditions = db.ruleDao().allConditions().groupBy { it.ruleId }
        val actions = db.ruleDao().allActions().groupBy { it.ruleId }

        val dests = JSONArray()
        db.destinationDao().all().forEach { d ->
            dests.put(JSONObject().apply {
                put("id", d.id)
                put("name", d.name)
                put("type", d.type)
                put("enabled", d.enabled)
                put("target", d.target)
                put("config", d.config ?: JSONObject.NULL)
                if (includeSecrets) {
                    val secret = settings.secret(d.id)
                    if (secret.isNotEmpty()) put("secret", secret)
                }
            })
        }

        val rules = JSONArray()
        db.ruleDao().allRules().forEach { r ->
            rules.put(JSONObject().apply {
                put("id", r.id)
                put("name", r.name)
                put("enabled", r.enabled)
                put("priority", r.priority)
                put("logic", r.logic)
                put("options", r.options ?: JSONObject.NULL)
                put("conditions", JSONArray().apply {
                    conditions[r.id].orEmpty().forEach { c ->
                        put(JSONObject().apply {
                            put("field", c.field)
                            put("operator", c.operator)
                            put("value", c.value)
                            put("caseSensitive", c.caseSensitive)
                        })
                    }
                })
                put("destinations", JSONArray(actions[r.id].orEmpty().map { it.destinationId }))
            })
        }

        return JSONObject().apply {
            put("app", "FlowSync")
            put("schema", SCHEMA)
            put("exportedAt", System.currentTimeMillis())
            put("includesSecrets", includeSecrets)
            put("destinations", dests)
            put("rules", rules)
        }.toString(2)
    }

    /** Replaces all rules and destinations. Throws IllegalArgumentException when the file is not valid. */
    suspend fun import(context: Context, text: String): Pair<Int, Int> {
        val root = try { JSONObject(text) } catch (e: Exception) { throw IllegalArgumentException("Not a FlowSync backup file") }
        require(root.optString("app") == "FlowSync") { "Not a FlowSync backup file" }
        require(root.optInt("schema") == SCHEMA) { "Unsupported backup version" }
        val destArray = root.optJSONArray("destinations") ?: JSONArray()
        val ruleArray = root.optJSONArray("rules") ?: JSONArray()
        require(destArray.length() <= MAX_ITEMS && ruleArray.length() <= MAX_ITEMS) { "Backup is too large" }

        val now = System.currentTimeMillis()
        val secrets = mutableMapOf<String, String>()
        val dests = (0 until destArray.length()).map { i ->
            val o = destArray.getJSONObject(i)
            val id = o.getString("id").take(64)
            val type = o.getString("type")
            require(type in DestType.ALL) { "Unknown destination type" }
            val secret = o.optString("secret", "")
            if (secret.isNotEmpty()) secrets[id] = secret
            val needsSecret = type == DestType.TELEGRAM || type == DestType.EMAIL
            DestinationEntity(
                id = id,
                name = o.getString("name").take(40),
                type = type,
                // Without its token or password a destination can't send, so it comes back switched off.
                enabled = o.optBoolean("enabled", true) && (!needsSecret || secret.isNotEmpty()),
                target = o.getString("target").take(500),
                createdAt = now + i,
                updatedAt = now,
                verifiedAt = null,
                config = if (o.isNull("config")) null else o.optString("config").ifBlank { null }?.take(4000),
            )
        }
        val destIds = dests.map { it.id }.toSet()

        val rules = mutableListOf<RuleEntity>()
        val conditions = mutableListOf<ConditionEntity>()
        val actions = mutableListOf<RuleActionEntity>()
        for (i in 0 until ruleArray.length()) {
            val o = ruleArray.getJSONObject(i)
            val ruleId = o.getString("id").take(64)
            rules += RuleEntity(
                id = ruleId,
                name = o.getString("name").take(60),
                enabled = o.optBoolean("enabled", false),
                priority = o.optInt("priority", 100).coerceIn(1, 999),
                logic = if (o.optString("logic") == Logic.OR) Logic.OR else Logic.AND,
                createdAt = now + i,
                updatedAt = now,
                options = if (o.isNull("options")) null else o.optString("options").ifBlank { null }?.take(8000),
            )
            val conds = o.optJSONArray("conditions") ?: JSONArray()
            for (j in 0 until minOf(conds.length(), 10)) {
                val c = conds.getJSONObject(j)
                val field = if (c.optString("field") == Field.SENDER) Field.SENDER else Field.BODY
                val op = c.optString("operator")
                require(op in Op.ALL) { "Unknown condition operator" }
                conditions += ConditionEntity(
                    id = java.util.UUID.randomUUID().toString(), ruleId = ruleId, field = field, operator = op,
                    value = c.optString("value").take(500), caseSensitive = c.optBoolean("caseSensitive", false), position = j,
                )
            }
            val targets = o.optJSONArray("destinations") ?: JSONArray()
            for (j in 0 until targets.length()) {
                val d = targets.optString(j)
                if (d in destIds) actions += RuleActionEntity(java.util.UUID.randomUUID().toString(), ruleId, d, j)
            }
        }

        val db = AppDatabase.get(context)
        val settings = SettingsStore.get(context)
        db.withTransaction {
            db.ruleDao().deleteAllActions()
            db.ruleDao().deleteAllConditions()
            db.ruleDao().deleteAllRules()
            db.destinationDao().all().forEach { settings.removeSecret(it.id) }
            db.destinationDao().deleteAll()
            dests.forEach { db.destinationDao().upsert(it) }
            rules.forEach { db.ruleDao().upsertRule(it) }
            db.ruleDao().insertConditions(conditions)
            db.ruleDao().insertActions(actions)
        }
        secrets.forEach { (id, value) -> settings.setSecret(id, value) }
        return rules.size to dests.size
    }
}
