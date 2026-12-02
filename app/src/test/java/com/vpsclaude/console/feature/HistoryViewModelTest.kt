package com.vpsclaude.console.feature

import app.cash.turbine.test
import com.vpsclaude.console.feature.history.HistoryUiState
import com.vpsclaude.console.feature.history.HistoryViewModel
import com.vpsclaude.console.testing.FakeConversationRepository
import com.vpsclaude.console.testing.MainDispatcherRule
import com.vpsclaude.console.testing.conversation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryViewModelTest {
    @get:Rule val main = MainDispatcherRule(StandardTestDispatcher())

    @Test fun `loading, then empty, then results, then search`() = runTest(main.dispatcher) {
        val repo = FakeConversationRepository()
        val vm = HistoryViewModel(repo)
        vm.state.test {
            assertEquals(HistoryUiState.Loading, awaitItem())
            advanceTimeBy(300)
            assertEquals(HistoryUiState.Empty(searching = false), awaitItem())

            repo.upsertConversation(conversation("a", title = "Fix login bug", updatedAt = 1))
            repo.upsertConversation(conversation("b", title = "Write README", updatedAt = 2))
            val all = awaitItem() as HistoryUiState.Success
            assertEquals(listOf("b", "a"), all.items.map { it.conversation.id })

            vm.setQuery("readme")
            advanceTimeBy(300)
            assertEquals(listOf("b"), (awaitItem() as HistoryUiState.Success).items.map { it.conversation.id })

            vm.setQuery("nothing-like-this")
            advanceTimeBy(300)
            assertEquals(HistoryUiState.Empty(searching = true), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun `rename trims and delete removes`() = runTest(main.dispatcher) {
        val repo = FakeConversationRepository()
        repo.upsertConversation(conversation("a"))
        val vm = HistoryViewModel(repo)
        vm.rename("a", "  New title  ")
        advanceTimeBy(10)
        assertEquals("New title", repo.conversations.value["a"]!!.title)
        vm.delete("a")
        advanceTimeBy(10)
        assertEquals(emptyMap<String, Any>(), repo.conversations.value)
    }
}
