package com.vpsclaude.console.core.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/** A user-facing message referenced by string resource, so ViewModels stay free of Context. */
data class UiMessage(@StringRes val resId: Int, val args: List<Any> = emptyList()) {
    @Composable
    fun text(): String = stringResource(resId, *args.toTypedArray())

    companion object {
        fun of(t: Throwable) = UiMessage(UserMessages.forThrowable(t))
    }
}
