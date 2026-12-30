package app.chronik.chronik_app.data

import android.content.Context
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Stores user-created recipes. Built-in recipes stay in code; custom recipes are
 * kept in recipes.json and mirrored into the global recipe registry so existing
 * recipeById() callers (Home, Detail, export, restore) see them immediately.
 */
class RecipeRepository(context: Context) {
    private val store = JsonFileStore<List<Recipe>>(
        context = context,
        fileName = "recipes.json",
        type = object : TypeToken<List<Recipe>>() {}.type,
        defaultValue = { emptyList() }
    )
    private val mutex = Mutex()
    private val _custom = MutableStateFlow(store.read())
    val custom: StateFlow<List<Recipe>> = _custom.asStateFlow()

    init {
        setCustomRecipes(_custom.value)
    }

    suspend fun save(recipe: Recipe) {
        mutex.withLock {
            val next = _custom.value.filterNot { it.id == recipe.id } + recipe
            store.write(next)
            _custom.value = next
            setCustomRecipes(next)
        }
    }

    suspend fun delete(id: String) {
        mutex.withLock {
            val next = _custom.value.filterNot { it.id == id }
            store.write(next)
            _custom.value = next
            setCustomRecipes(next)
        }
    }
}
