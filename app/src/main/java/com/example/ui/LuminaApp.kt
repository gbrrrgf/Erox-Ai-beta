package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.AppTab
import com.example.model.GenerationState
import com.example.ui.components.ChatComposerBar
import com.example.ui.components.ChatMessageBubble
import com.example.ui.components.HeroWelcomeState
import com.example.ui.components.ModeSelectorRow
import com.example.ui.screens.ExplorePromptsScreen
import com.example.ui.theme.LuminaTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LuminaApp(viewModel: AiViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    val copiedMessage = stringResource(R.string.copied_snackbar)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onImageSelected(uri.toString())
        }
    }

    LuminaTheme(darkTheme = uiState.isDarkTheme) {
        val bgTop = MaterialTheme.colorScheme.background
        val bgAccent = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(bgAccent, bgTop, bgTop)
                    )
                )
        ) {
            val useNavigationRail = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (useNavigationRail) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.navigationBars),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Spacer(modifier = Modifier.height(16.dp))
                        NavigationRailItem(
                            selected = uiState.activeTab == AppTab.CHAT,
                            onClick = { viewModel.onSelectTab(AppTab.CHAT) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.CHAT) {
                                        Icons.Rounded.Forum
                                    } else {
                                        Icons.Outlined.Forum
                                    },
                                    contentDescription = stringResource(R.string.nav_chat)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_chat)) },
                            modifier = Modifier.testTag("nav_chat_rail")
                        )
                        NavigationRailItem(
                            selected = uiState.activeTab == AppTab.EXPLORE,
                            onClick = { viewModel.onSelectTab(AppTab.EXPLORE) },
                            icon = {
                                Icon(
                                    imageVector = if (uiState.activeTab == AppTab.EXPLORE) {
                                        Icons.Rounded.AutoAwesome
                                    } else {
                                        Icons.Outlined.AutoAwesome
                                    },
                                    contentDescription = stringResource(R.string.nav_explore)
                                )
                            },
                            label = { Text(stringResource(R.string.nav_explore)) },
                            modifier = Modifier.testTag("nav_explore_rail")
                        )
                    }
                }

                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = Color.Transparent,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    topBar = {
                        CenterAlignedTopAppBar(
                            colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                containerColor = Color.Transparent
                            ),
                            navigationIcon = {
                                IconButton(
                                    onClick = viewModel::onToggleTheme,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("theme_toggle_button")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isDarkTheme) {
                                            Icons.Rounded.LightMode
                                        } else {
                                            Icons.Rounded.DarkMode
                                        },
                                        contentDescription = stringResource(R.string.action_toggle_theme),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            },
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Image(
                                        painter = painterResource(
                                            id = R.drawable.img_lumina_orb_1796743827593
                                        ),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                    )
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            },
                            actions = {
                                IconButton(
                                    onClick = viewModel::onNewConversation,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("new_chat_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AddComment,
                                        contentDescription = stringResource(R.string.action_new_chat),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        )
                    },
                    bottomBar = {
                        if (!useNavigationRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                windowInsets = WindowInsets.navigationBars
                            ) {
                                NavigationBarItem(
                                    selected = uiState.activeTab == AppTab.CHAT,
                                    onClick = { viewModel.onSelectTab(AppTab.CHAT) },
                                    icon = {
                                        Icon(
                                            imageVector = if (uiState.activeTab == AppTab.CHAT) {
                                                Icons.Rounded.Forum
                                            } else {
                                                Icons.Outlined.Forum
                                            },
                                            contentDescription = stringResource(R.string.nav_chat)
                                        )
                                    },
                                    label = { Text(stringResource(R.string.nav_chat)) },
                                    modifier = Modifier.testTag("nav_chat_bar")
                                )
                                NavigationBarItem(
                                    selected = uiState.activeTab == AppTab.EXPLORE,
                                    onClick = { viewModel.onSelectTab(AppTab.EXPLORE) },
                                    icon = {
                                        Icon(
                                            imageVector = if (uiState.activeTab == AppTab.EXPLORE) {
                                                Icons.Rounded.AutoAwesome
                                            } else {
                                                Icons.Outlined.AutoAwesome
                                            },
                                            contentDescription = stringResource(R.string.nav_explore)
                                        )
                                    },
                                    label = { Text(stringResource(R.string.nav_explore)) },
                                    modifier = Modifier.testTag("nav_explore_bar")
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = 760.dp)
                                .fillMaxWidth()
                        ) {
                            when (uiState.activeTab) {
                                AppTab.CHAT -> {
                                    ChatWorkspace(
                                        uiState = uiState,
                                        onModeSelected = viewModel::onModeSelected,
                                        onInputChanged = viewModel::onInputChanged,
                                        onAttachImageClick = {
                                            photoPickerLauncher.launch(
                                                PickVisualMediaRequest(
                                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                                )
                                            )
                                        },
                                        onRemoveImageClick = { viewModel.onImageSelected(null) },
                                        onSendClick = { viewModel.sendMessage() },
                                        onStopClick = viewModel::onStopGeneration,
                                        onQuickPromptClick = { prompt ->
                                            viewModel.sendMessage(overridePrompt = prompt)
                                        },
                                        onCopyMessage = { text ->
                                            clipboardManager.setText(AnnotatedString(text))
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(copiedMessage)
                                            }
                                        }
                                    )
                                }

                                AppTab.EXPLORE -> {
                                    ExplorePromptsScreen(
                                        templates = uiState.promptTemplates,
                                        selectedCategory = uiState.selectedCategory,
                                        onSelectCategory = viewModel::onSelectCategory,
                                        onUseTemplate = viewModel::onUsePromptTemplate,
                                        onNavigateBack = { viewModel.onSelectTab(AppTab.CHAT) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatWorkspace(
    uiState: AiUiState,
    onModeSelected: (com.example.model.AiMode) -> Unit,
    onInputChanged: (String) -> Unit,
    onAttachImageClick: () -> Unit,
    onRemoveImageClick: () -> Unit,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit,
    onQuickPromptClick: (String) -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val listState = rememberLazyListState()
    val isGenerating = uiState.generationState is GenerationState.Thinking ||
        uiState.generationState is GenerationState.Streaming

    LaunchedEffect(uiState.messages.size, uiState.messages.lastOrNull()?.text?.length) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        ModeSelectorRow(
            selectedMode = uiState.selectedMode,
            onModeSelected = onModeSelected,
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
        )

        Box(modifier = Modifier.weight(1f)) {
            if (uiState.messages.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    HeroWelcomeState(
                        selectedMode = uiState.selectedMode,
                        onQuickPromptClick = onQuickPromptClick
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { message ->
                        ChatMessageBubble(
                            message = message,
                            onCopyClick = onCopyMessage
                        )
                    }
                }
            }
        }

        if (uiState.generationState is GenerationState.Error) {
            Text(
                text = uiState.generationState.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        ChatComposerBar(
            inputText = uiState.inputText,
            pendingImageUri = uiState.pendingImageUri,
            isGenerating = isGenerating,
            onInputChanged = onInputChanged,
            onAttachImageClick = onAttachImageClick,
            onRemoveImageClick = onRemoveImageClick,
            onSendClick = onSendClick,
            onStopClick = onStopClick,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}
