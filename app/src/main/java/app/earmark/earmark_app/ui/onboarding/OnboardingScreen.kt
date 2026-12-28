package app.earmark.earmark_app.ui.onboarding

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.earmark.earmark_app.data.PreferencesRepository
import app.earmark.earmark_app.ui.components.EarmarkLogo
import app.earmark.earmark_app.ui.components.RecordingSignal
import app.earmark.earmark_app.ui.components.WaveformMark
import app.earmark.earmark_app.ui.components.Wordmark
import app.earmark.earmark_app.ui.theme.Tangerine

private data class OnboardingPage(
    val eyebrow: String,
    val title: String,
    val body: String
)

private val pages = listOf(
    OnboardingPage(
        eyebrow = "Private by design",
        title = "Your conversations,\nkept close.",
        body = "Record long meetings, lectures and voice memos without a time limit. Every recording stays on this device as open files you can export any time."
    ),
    OnboardingPage(
        eyebrow = "Your models",
        title = "Your keys.\nYour providers.",
        body = "Connect OpenAI, Anthropic, Gemini, Groq, OpenRouter or any compatible endpoint. API keys live in Android Keystore and are never included in exports."
    ),
    OnboardingPage(
        eyebrow = "Stay present",
        title = "One tap,\nthen listen.",
        body = "Pause, earmark the moment and lock your screen. When you stop, Earmark sends audio to your chosen provider to transcribe and label speakers."
    ),
    OnboardingPage(
        eyebrow = "Make it yours",
        title = "Notes that sound\nlike your work.",
        body = "Choose the kind of recording you make most. Earmark picks a starting recipe and you can switch it before generating notes."
    ),
    OnboardingPage(
        eyebrow = "Ready when you are",
        title = "A quiet recorder\nwith a sharp memory.",
        body = "Microphone access is requested only when you first tap Record. Standard quality uses Ogg Opus at 32 kbps mono, with a crash-safe file on disk."
    )
)

@Composable
fun OnboardingScreen(
    preferences: PreferencesRepository,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    var lastBackAt by remember { mutableLongStateOf(0L) }
    var selectedRecipe by remember { mutableStateOf(preferences.lastRecipeId) }
    var selectedStyle by remember { mutableIntStateOf(1) }

    BackHandler {
        val now = System.currentTimeMillis()
        if (now - lastBackAt < 2000L) {
            activityExit(context)
        } else {
            lastBackAt = now
            Toast.makeText(context, "Press back again to exit Earmark", Toast.LENGTH_SHORT).show()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                EarmarkLogo()
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    preferences.setOnboardingDone(true)
                    onFinished()
                }) {
                    Text("Skip", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { pageIndex ->
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    OnboardingHero(index = pageIndex)
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = pages[pageIndex].eyebrow.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = pages[pageIndex].title,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = pages[pageIndex].body,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(0.95f)
                    )
                    if (pageIndex == 3) {
                        Spacer(Modifier.height(18.dp))
                        ProfileChooser(
                            selectedRecipe = selectedRecipe,
                            onSelect = {
                                selectedRecipe = it
                                preferences.lastRecipeId = it
                            }
                        )
                        Spacer(Modifier.height(10.dp))
                        StyleChooser(selected = selectedStyle, onSelect = { selectedStyle = it })
                    }
                    if (pageIndex == 4) {
                        Spacer(Modifier.height(18.dp))
                        ReliabilityRows()
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                pages.indices.forEach { index ->
                    val active = index == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = if (active) 22.dp else 7.dp, height = 7.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                    )
                }
            }

            Button(
                onClick = {
                    if (pagerState.currentPage < pages.lastIndex) {
                        scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    } else {
                        preferences.setOnboardingDone(true)
                        onFinished()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Text(
                    if (pagerState.currentPage == pages.lastIndex) "Start using Earmark" else "Continue",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.size(10.dp))
                Icon(
                    if (pagerState.currentPage == pages.lastIndex) Icons.Rounded.Check else Icons.Rounded.ArrowForward,
                    contentDescription = null
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun OnboardingHero(index: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(232.dp)
                .clip(CircleShape)
                .background(
                    when (index) {
                        0 -> MaterialTheme.colorScheme.primaryContainer
                        1 -> MaterialTheme.colorScheme.secondaryContainer
                        2 -> MaterialTheme.colorScheme.primary
                        3 -> MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                )
        )
        when (index) {
            0 -> WaveformMark(
                modifier = Modifier.size(width = 154.dp, height = 110.dp),
                barsColor = MaterialTheme.colorScheme.primary,
                accent = Tangerine
            )

            1 -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("OpenAI", "Anthropic", "Gemini", "OpenRouter").forEachIndexed { i, name ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (i == 0) Icons.Rounded.Key else Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(name, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            2 -> Box(contentAlignment = Alignment.Center) {
                RecordingSignal(Modifier.size(132.dp))
                Icon(
                    Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(48.dp)
                )
            }

            3 -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(
                    Icons.Rounded.GraphicEq to "Clear audio",
                    Icons.Rounded.AutoAwesome to "Useful notes",
                    Icons.Rounded.Shield to "Local files"
                ).forEach { (icon, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            else -> Icon(
                Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(94.dp)
            )
        }
    }
}

@Composable
private fun ProfileChooser(selectedRecipe: String, onSelect: (String) -> Unit) {
    val options = listOf(
        "meeting" to "Meetings",
        "study-notes" to "Lectures",
        "interview" to "Interviews",
        "journal" to "Voice memos"
    )
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (id, label) ->
            FilterChip(
                selected = selectedRecipe == id,
                onClick = { onSelect(id) },
                label = { Text(label) }
            )
        }
    }
}

@Composable
private fun StyleChooser(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
    ) {
        listOf("Brief", "Balanced", "Detailed").forEachIndexed { index, label ->
            FilterChip(
                selected = selected == index,
                onClick = { onSelect(index) },
                label = { Text(label) }
            )
        }
    }
}

@Composable
private fun ReliabilityRows() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        listOf(
            "Standard quality · Ogg Opus 32 kbps mono",
            "Crash-safe writes every few seconds",
            "No account · no analytics · no Earmark server"
        ).forEach { line ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(10.dp))
                Text(line, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun activityExit(context: android.content.Context) {
    (context as? android.app.Activity)?.finish()
}
