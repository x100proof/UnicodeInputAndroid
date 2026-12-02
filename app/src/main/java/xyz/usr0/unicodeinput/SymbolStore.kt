package xyz.usr0.unicodeinput

import android.content.Context
import org.json.JSONObject

/** How the service swaps a command for its symbol. Apps differ in which works. */
enum class ReplaceMethod(val label: String) {
    /** Rewrite the whole field (ACTION_SET_TEXT), then place the cursor. No clipboard use. */
    SET_TEXT("Rewrite the field"),
    /** Select the command and paste the symbol over it. Replaces the clipboard. */
    PASTE("Paste over the command"),
}

/**
 * The catalog, the user's choices and the merged table, shared by the service and the
 * settings screen (same process). Choices are stored as `{classID: setID | "none"}`, as
 * on macOS; a missing class means its default.
 */
object SymbolStore {
    private const val PREFS = "unicodeinput"
    private const val KEY_ACTIVE_SETS = "active_sets"
    private const val KEY_METHOD = "replace_method"
    private const val KEY_SUGGESTIONS = "suggestions"
    private const val KEY_LEADER = "leader"

    @Volatile var table: SymbolTable = SymbolTable(emptyMap())
        private set

    @Volatile private var catalog: Catalog? = null

    private val browseCache = HashMap<String, Browse>()

    /** The finder's data for each active set, in catalog order. */
    @Synchronized
    fun activeBrowse(context: Context): List<Browse> =
        catalog(context).activeSets(choices(context)).map { set ->
            browseCache.getOrPut(set.id) { Browse.parse(asset(context, "Sets/browse/${set.id}.json")) }
        }

    private const val KEY_SETUP_DONE = "setup_done"

    /** Whether the first-run setup has been completed (or skipped). */
    fun setupDone(context: Context): Boolean = prefs(context).getBoolean(KEY_SETUP_DONE, false)

    fun setSetupDone(context: Context, done: Boolean) {
        prefs(context).edit().putBoolean(KEY_SETUP_DONE, done).apply()
    }

    fun catalog(context: Context): Catalog =
        catalog ?: Catalog.parse(asset(context, "Sets/catalog.json")).also { catalog = it }

    @Synchronized
    fun reload(context: Context) {
        val cat = catalog(context)
        val (merged, skipped) = cat.table(choices(context)) { set ->
            Catalog.parseSet(asset(context, "Sets/${set.file}"))
        }
        table = merged
        if (skipped.isNotEmpty()) {
            // Rule 3 is enforced by the unit tests, so this means a bad data sync.
            Diag.log("merge_conflict", "count" to skipped.size, "first" to skipped.first().toString())
        }
        Diag.log("table_loaded", "commands" to merged.size, "sets" to cat.activeSets(choices(context)).joinToString { it.id })
    }

    fun choices(context: Context): Map<String, String> {
        val raw = prefs(context).getString(KEY_ACTIVE_SETS, null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
    }

    fun setChoice(context: Context, classId: String, setId: String) {
        val updated = JSONObject(choices(context).plus(classId to setId))
        prefs(context).edit().putString(KEY_ACTIVE_SETS, updated.toString()).apply()
        reload(context)
    }

    fun method(context: Context): ReplaceMethod =
        runCatching { ReplaceMethod.valueOf(prefs(context).getString(KEY_METHOD, null)!!) }
            .getOrDefault(ReplaceMethod.SET_TEXT)

    fun setMethod(context: Context, method: ReplaceMethod) {
        prefs(context).edit().putString(KEY_METHOD, method.name).apply()
    }

    /** What starts a command: `\` unless the user picked an easier key. */
    fun leader(context: Context): Leader =
        runCatching { Leader.valueOf(prefs(context).getString(KEY_LEADER, null)!!) }
            .getOrDefault(Leader.BACKSLASH)

    fun setLeader(context: Context, leader: Leader) {
        prefs(context).edit().putString(KEY_LEADER, leader.name).apply()
    }

    /** Whether to show the suggestion list while a command is being typed. */
    fun suggestions(context: Context): Boolean = prefs(context).getBoolean(KEY_SUGGESTIONS, true)

    fun setSuggestions(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_SUGGESTIONS, on).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun asset(context: Context, path: String): String =
        context.assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) }
}
