@file:OptIn(ExperimentalComposeUiApi::class)

package com.dozy.mobile.feature.character.presentation.create

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dozy.mobile.core.presentation.components.AvatarImage
import com.dozy.mobile.feature.character.domain.model.CatalogAvatar
import com.dozy.mobile.resources.Res
import com.dozy.mobile.resources.animal
import com.dozy.mobile.resources.appearance
import com.dozy.mobile.resources.avatar_animal_group
import com.dozy.mobile.resources.avatar_catalog_empty
import com.dozy.mobile.resources.avatar_catalog_failed
import com.dozy.mobile.resources.avatar_choose
import com.dozy.mobile.resources.avatar_person_group
import com.dozy.mobile.resources.back
import com.dozy.mobile.resources.character_appearance_placeholder
import com.dozy.mobile.resources.character_edit
import com.dozy.mobile.resources.character_inspiration
import com.dozy.mobile.resources.character_name
import com.dozy.mobile.resources.character_name_placeholder
import com.dozy.mobile.resources.character_personality_placeholder
import com.dozy.mobile.resources.character_preview_intro
import com.dozy.mobile.resources.character_preview_title
import com.dozy.mobile.resources.character_save_failed
import com.dozy.mobile.resources.character_unavailable
import com.dozy.mobile.resources.characters_retry
import com.dozy.mobile.resources.child
import com.dozy.mobile.resources.fantasy
import com.dozy.mobile.resources.new_character
import com.dozy.mobile.resources.other
import com.dozy.mobile.resources.personality
import com.dozy.mobile.resources.save_character
import com.dozy.mobile.resources.saving_character
import com.dozy.mobile.resources.who_is_this_hero
import com.dozy.mobile.resources.your_hero
import com.dozy.mobile.ui.common.DozyActionButton
import com.dozy.mobile.ui.common.DozyFormField
import com.dozy.mobile.ui.common.DozyLayout
import com.dozy.mobile.ui.theme.DozyColors
import com.kjursa.foundation.compose.mvi.MviScreen
import com.kjursa.foundation.compose.theme.UiSpacing
import com.kjursa.foundation.presentation.text.UiText
import com.kjursa.foundation.presentation.text.resolve
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private data class HeroType(
    val value: String,
    val label: StringResource,
    val icon: ImageVector,
)

private val heroTypes =
    listOf(
        HeroType("Child", Res.string.child, Icons.Default.Face),
        HeroType("Animal", Res.string.animal, Icons.Default.Pets),
        HeroType("Fantasy", Res.string.fantasy, Icons.Default.AutoAwesome),
        HeroType("Other", Res.string.other, Icons.Default.Stars),
    )

@Composable
internal fun CreateCharacterScreen(viewModel: CreateCharacterViewModel) {
    BackHandler { viewModel.dispatch(CreateCharacterAction.BackClicked) }
    DisposableEffect(viewModel) {
        viewModel.resume()
        onDispose { viewModel.abandon() }
    }
    MviScreen(
        viewModel = viewModel,
    ) { state, dispatch ->
        val name = state.displayName.resolve()
        val personality = state.displayPersonality.resolve()
        val appearance = state.displayAppearance.resolve()
        val formEnabled = !state.busy && !state.unavailable && state.loadError == null
        Box(Modifier.fillMaxSize().imePadding().background(MaterialTheme.colorScheme.background)) {
            CharacterScreenGlows()
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                CharacterHeader(state.editingId != null) { dispatch(CreateCharacterAction.BackClicked) }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = UiSpacing.x3),
                    verticalArrangement = Arrangement.spacedBy(UiSpacing.x3),
                ) {
                    if (state.loading) CircularProgressIndicator()
                    if (state.unavailable) Text(stringResource(Res.string.character_unavailable))
                    state.loadError?.let {
                        Text(it.resolve(), color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = { dispatch(CreateCharacterAction.RetryLoadClicked) }) {
                            Text(stringResource(Res.string.characters_retry))
                        }
                    }
                    CharacterPreview(name, state.avatarUrl)
                    if (state.editingId == null && name.isBlank()) Text(stringResource(Res.string.character_inspiration))
                    HeroTypePicker(
                        state.selectedType,
                        formEnabled,
                    ) { dispatch(CreateCharacterAction.TypeSelected(it)) }
                    state.typeError?.let { Text(it.resolve(), color = MaterialTheme.colorScheme.error) }
                    if (!state.loading && !state.unavailable && state.loadError == null) {
                        AvatarPicker(state, formEnabled, dispatch)
                    }
                    CharacterDetails(
                        enabled = formEnabled,
                        nameError = state.nameError,
                        personalityError = state.personalityError,
                        appearanceError = state.appearanceError,
                        name = name,
                        onNameChange = { dispatch(CreateCharacterAction.NameChanged(it)) },
                        personality = personality,
                        onPersonalityChange = { dispatch(CreateCharacterAction.PersonalityChanged(it)) },
                        appearance = appearance,
                        onAppearanceChange = { dispatch(CreateCharacterAction.AppearanceChanged(it)) },
                    )
                    when (state.saveStatus) {
                        SaveStatus.SAVING -> Text(stringResource(Res.string.saving_character))
                        SaveStatus.FAILURE ->
                            Text(
                                stringResource(Res.string.character_save_failed),
                                color = MaterialTheme.colorScheme.error,
                            )
                        SaveStatus.EDITING -> Unit
                    }
                    SaveCharacterButton(
                        onSave = { dispatch(CreateCharacterAction.SaveClicked) },
                        saving = state.saveStatus == SaveStatus.SAVING,
                        canSave = state.canSave,
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
private fun CharacterScreenGlows() {
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(
                Brush.radialGradient(
                    listOf(DozyColors.brandTeal.copy(alpha = .075f), Color.Transparent),
                    Offset(
                        size.width,
                        size.height * .03f,
                    ),
                    size.width,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(DozyColors.brandCoral.copy(alpha = .043f), Color.Transparent),
                    Offset(
                        0f,
                        size.height * .18f,
                    ),
                    size.width * .8f,
                ),
            )
        },
    )
}

@Composable
private fun CharacterHeader(
    editing: Boolean,
    onBack: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = UiSpacing.x3, vertical = UiSpacing.x2),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(Res.string.back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Text(
            stringResource(if (editing) Res.string.character_edit else Res.string.new_character).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.5.sp,
        )
        Spacer(Modifier.size(44.dp))
    }
}

@Composable
private fun CharacterPreview(
    name: String,
    avatarUrl: String?,
) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            modifier = Modifier.padding(top = 15.dp, bottom = 25.dp).size(190.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.background,
            border = BorderStroke(5.dp, MaterialTheme.colorScheme.surface),
        ) {
            if (avatarUrl != null) {
                AvatarImage(avatarUrl, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Default.Face, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(Res.string.your_hero), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text(
            name.ifBlank { stringResource(Res.string.character_preview_title) },
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 29.sp),
        )
        Text(
            stringResource(Res.string.character_preview_intro),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HeroTypePicker(
    selected: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(UiSpacing.x2)) {
        Text(
            stringResource(Res.string.who_is_this_hero),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(UiSpacing.x1)) {
            heroTypes.forEach { type ->
                val isSelected = type.value == selected
                val typeShape = RoundedCornerShape(20.dp)
                Surface(
                    modifier = Modifier.weight(1f).clip(typeShape).clickable(enabled = enabled) { onSelect(type.value) },
                    shape = typeShape,
                    color = MaterialTheme.colorScheme.surface,
                    border =
                        BorderStroke(
                            if (isSelected) 2.dp else 1.dp,
                            if (isSelected) DozyColors.selectionControl else MaterialTheme.colorScheme.outline,
                        ),
                ) {
                    Column(
                        Modifier.padding(vertical = UiSpacing.x2),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(UiSpacing.x1),
                    ) {
                        Icon(
                            type.icon,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            stringResource(type.label),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun CharacterDetails(
    enabled: Boolean,
    nameError: UiText?,
    personalityError: UiText?,
    appearanceError: UiText?,
    name: String,
    onNameChange: (String) -> Unit,
    personality: String,
    onPersonalityChange: (String) -> Unit,
    appearance: String,
    onAppearanceChange: (String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(DozyLayout.cardPadding), verticalArrangement = Arrangement.spacedBy(DozyLayout.contentGap)) {
            DozyFormField(
                label = stringResource(Res.string.character_name),
                enabled = enabled,
                placeholder = stringResource(Res.string.character_name_placeholder),
                value = name,
                onValueChange = onNameChange,
                error = nameError?.resolve(),
                singleLine = true,
            )
            DozyFormField(
                label = stringResource(Res.string.personality),
                enabled = enabled,
                placeholder = stringResource(Res.string.character_personality_placeholder),
                value = personality,
                onValueChange = onPersonalityChange,
                error = personalityError?.resolve(),
                minimumHeight = 96.dp,
            )
            DozyFormField(
                label = stringResource(Res.string.appearance),
                enabled = enabled,
                placeholder = stringResource(Res.string.character_appearance_placeholder),
                value = appearance,
                onValueChange = onAppearanceChange,
                error = appearanceError?.resolve(),
                minimumHeight = 112.dp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AvatarPicker(
    state: CreateCharacterUiState,
    enabled: Boolean,
    dispatch: (CreateCharacterAction) -> Unit,
) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(UiSpacing.x2)) {
        Text(stringResource(Res.string.avatar_choose), style = MaterialTheme.typography.titleMedium)
        when {
            state.avatarsLoading -> CircularProgressIndicator(modifier = Modifier.size(24.dp))
            state.avatarsFailed -> {
                Text(stringResource(Res.string.avatar_catalog_failed), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { dispatch(CreateCharacterAction.RetryAvatarsClicked) }, enabled = enabled) {
                    Text(stringResource(Res.string.characters_retry))
                }
            }
            state.avatars.isEmpty() -> Text(stringResource(Res.string.avatar_catalog_empty))
            else ->
                CatalogAvatar.Category.entries.forEach { category ->
                    val options = state.avatars.filter { it.category == category }
                    if (options.isNotEmpty()) {
                        val label =
                            when (category) {
                                CatalogAvatar.Category.PERSON -> Res.string.avatar_person_group
                                CatalogAvatar.Category.ANIMAL -> Res.string.avatar_animal_group
                            }
                        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(UiSpacing.x2),
                            verticalArrangement = Arrangement.spacedBy(UiSpacing.x2),
                        ) {
                            options.forEach { option ->
                                val id = option.avatar.id.value
                                AvatarOption(option, state.avatarId == id, enabled) {
                                    dispatch(CreateCharacterAction.AvatarSelected(id))
                                }
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun AvatarOption(
    option: CatalogAvatar,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    Surface(
        modifier = Modifier.clip(shape).selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect),
        shape = shape,
        border =
            BorderStroke(
                if (selected) 2.dp else 1.dp,
                if (selected) DozyColors.selectionControl else MaterialTheme.colorScheme.outline,
            ),
    ) {
        Column(Modifier.padding(UiSpacing.x2), horizontalAlignment = Alignment.CenterHorizontally) {
            AvatarImage(option.avatar.url.value, "", Modifier.size(64.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            Text(option.name, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SaveCharacterButton(
    onSave: () -> Unit,
    saving: Boolean,
    canSave: Boolean,
) {
    DozyActionButton(onClick = onSave, enabled = canSave) {
        if (saving) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        } else {
            Text(stringResource(Res.string.save_character), fontWeight = FontWeight.Black)
            Icon(Icons.Default.CheckCircle, null, Modifier.padding(start = 8.dp).size(20.dp))
        }
    }
}
