package com.vpsclaude.console.feature.files

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vpsclaude.console.R
import com.vpsclaude.console.core.common.Formatting
import com.vpsclaude.console.core.common.UiMessage
import com.vpsclaude.console.core.designsystem.Spacing
import com.vpsclaude.console.core.designsystem.Vcc
import com.vpsclaude.console.core.ui.AppTopBar
import com.vpsclaude.console.core.ui.CodeBlock
import com.vpsclaude.console.core.ui.EmptyState
import com.vpsclaude.console.core.ui.ErrorState
import com.vpsclaude.console.core.ui.LoadingState
import com.vpsclaude.console.core.ui.MarkdownText
import com.vpsclaude.console.domain.model.FilePreview
import com.vpsclaude.console.domain.repository.RemoteFileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PreviewState {
    data object Loading : PreviewState
    data class Loaded(val preview: FilePreview) : PreviewState
    data class Failed(val message: UiMessage) : PreviewState
}

@HiltViewModel
class FilePreviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val files: RemoteFileRepository,
) : ViewModel() {
    val serverId: Long = checkNotNull(savedStateHandle.get<Long>("serverId"))
    val path: String = checkNotNull(savedStateHandle.get<String>("path"))
    private val _state = MutableStateFlow<PreviewState>(PreviewState.Loading)
    val state = _state.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        _state.value = PreviewState.Loading
        _state.value = runCatching { files.preview(serverId, path) }
            .fold({ PreviewState.Loaded(it) }, { if (it is kotlinx.coroutines.CancellationException) throw it else PreviewState.Failed(UiMessage.of(it)) })
    }
}

@Composable
fun FilePreviewScreen(onBack: () -> Unit, viewModel: FilePreviewViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val name = viewModel.path.substringAfterLast('/')
    Scaffold(
        topBar = { AppTopBar(name, onBack = onBack, subtitle = viewModel.path) },
        containerColor = Vcc.colors.background,
    ) { padding ->
        when (val s = state) {
            PreviewState.Loading -> LoadingState(Modifier.padding(padding))
            is PreviewState.Failed -> ErrorState(s.message.text(), Modifier.padding(padding), onRetry = { viewModel.load() })
            is PreviewState.Loaded -> {
                val p = s.preview
                val text = p.text
                if (p.isBinary || text == null) {
                    EmptyState(Icons.Outlined.Description, stringResource(R.string.preview_binary_title),
                        stringResource(R.string.preview_binary_body, Formatting.bytes(p.totalSize)), Modifier.padding(padding))
                } else {
                    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(Spacing.screenGutter)) {
                        if (p.truncated) Text(stringResource(R.string.preview_truncated, Formatting.bytes(p.totalSize)), style = Vcc.type.metadata, color = Vcc.colors.warning)
                        val ext = name.substringAfterLast('.', "").lowercase()
                        if (ext == "md" || ext == "markdown") MarkdownText(text)
                        else CodeBlock(text, ext.ifEmpty { null }, collapsedLines = Int.MAX_VALUE)
                    }
                }
            }
        }
    }
}
