package app.earmark.earmark_app.ui.recipes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Handshake
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.earmark.earmark_app.data.Recipe
import app.earmark.earmark_app.data.allRecipes
import app.earmark.earmark_app.data.isBuiltInRecipe
import app.earmark.earmark_app.ui.components.EarmarkCard
import app.earmark.earmark_app.ui.components.SectionLabel
import app.earmark.earmark_app.util.Ulid
import app.earmark.earmark_app.util.slugify

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipesScreen(
    defaultRecipeId: String,
    onUseRecipe: (String) -> Unit,
    onCreateRecipe: (Recipe) -> Unit,
    modifier: Modifier = Modifier
) {
    var selected by remember { mutableStateOf<Recipe?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    val recipes = allRecipes
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "Recipes",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                "A recipe is the instruction set that shapes your AI notes. Switch it before generating any summary.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
            OutlinedButton(
                onClick = { showEditor = true },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("New custom recipe")
            }
        }
        items(recipes, key = { it.id }) { recipe ->
            RecipeCard(
                recipe = recipe,
                selected = recipe.id == defaultRecipeId,
                isCustom = !isBuiltInRecipe(recipe.id),
                onClick = { selected = recipe }
            )
        }
    }

    selected?.let { recipe ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selected = null },
            sheetState = sheetState
        ) {
            RecipeSheet(
                recipe = recipe,
                isDefault = recipe.id == defaultRecipeId,
                onUse = {
                    onUseRecipe(recipe.id)
                    selected = null
                }
            )
        }
    }

    if (showEditor) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showEditor = false },
            sheetState = sheetState
        ) {
            RecipeEditorSheet(
                onDismiss = { showEditor = false },
                onCreate = { name, tagline, prompt ->
                    val cleanName = name.trim()
                    val base = slugify(cleanName).ifBlank { "recipe" }
                    onCreateRecipe(
                        Recipe(
                            id = "custom-$base-${Ulid.new().takeLast(6)}",
                            name = cleanName,
                            tagline = tagline.trim().ifBlank { "Custom recipe" },
                            description = tagline.trim().ifBlank { "A custom instruction set for your notes." },
                            prompt = prompt.trim(),
                            symbol = "edit_note"
                        )
                    )
                    showEditor = false
                }
            )
        }
    }
}

@Composable
private fun RecipeEditorSheet(
    onDismiss: () -> Unit,
    onCreate: (name: String, tagline: String, prompt: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var tagline by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
            .navigationBarsPadding()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("New custom recipe", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Describe the sections and rules the model should follow. It will still cite timestamps and use only the transcript.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Recipe name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = tagline,
            onValueChange = { tagline = it },
            label = { Text("Short tagline (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text("Instructions") },
            placeholder = { Text("e.g. Turn this into a project brief with Goals, Risks, Next steps…") },
            minLines = 6,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDismiss) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onCreate(name, tagline, prompt) },
                enabled = name.isNotBlank() && prompt.isNotBlank(),
                shape = MaterialTheme.shapes.extraLarge
            ) { Text("Save recipe") }
        }
    }
}

@Composable
private fun RecipeCard(recipe: Recipe, selected: Boolean, isCustom: Boolean, onClick: () -> Unit) {
    EarmarkCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    recipeIcon(recipe.symbol),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(23.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        recipe.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Default recipe",
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
                Text(
                    recipe.tagline,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 2.dp)
                )
                if (isCustom) {
                    Text(
                        "Custom recipe",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Text(
                    recipe.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun RecipeSheet(recipe: Recipe, isDefault: Boolean, onUse: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
            .navigationBarsPadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    recipeIcon(recipe.symbol),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary
                )
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(recipe.name, style = MaterialTheme.typography.headlineSmall)
                Text(recipe.tagline, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(recipe.description, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        SectionLabel("What this recipe asks for")
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Text(
                text = recipe.prompt.trim(),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onUse,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = MaterialTheme.shapes.extraLarge,
            enabled = !isDefault
        ) {
            Text(if (isDefault) "Default for new recordings" else "Use for new recordings")
        }
        if (!isDefault) {
            Text(
                "You can still switch recipes on any recording before you tap Generate.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

internal fun recipeIcon(symbol: String): ImageVector = when (symbol) {
    "groups" -> Icons.Rounded.Groups
    "school" -> Icons.Rounded.School
    "record_voice_over" -> Icons.Rounded.RecordVoiceOver
    "favorite" -> Icons.Rounded.Favorite
    "lightbulb" -> Icons.Rounded.Lightbulb
    "handshake" -> Icons.Rounded.Handshake
    "edit_note" -> Icons.Rounded.EditNote
    "task_alt" -> Icons.Rounded.TaskAlt
    else -> Icons.Rounded.EditNote
}
