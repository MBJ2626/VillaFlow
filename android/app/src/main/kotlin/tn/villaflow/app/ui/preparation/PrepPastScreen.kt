package tn.villaflow.app.ui.preparation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tn.villaflow.app.R
import tn.villaflow.app.domain.CurrentVilla
import tn.villaflow.app.domain.PrepData
import tn.villaflow.app.domain.Synchronizer
import tn.villaflow.app.domain.progress
import tn.villaflow.app.ui.VillaListViewModel
import tn.villaflow.app.ui.components.EmptyState
import tn.villaflow.app.ui.components.Explanation
import tn.villaflow.app.ui.components.LoadingRow
import tn.villaflow.app.ui.components.SectionCard
import tn.villaflow.app.ui.components.TitledScreen

@HiltViewModel
class PrepPastViewModel @Inject constructor(villa: CurrentVilla, sync: Synchronizer) :
    VillaListViewModel(villa, sync) {
    private val mutablePrep = MutableStateFlow<PrepData?>(null)
    val prep: StateFlow<PrepData?> = mutablePrep.asStateFlow()

    init {
        follow { mutablePrep.value = it.prep }
    }
}

/** The preparations already closed, the latest arrival first. Each opens in reading. */
@Composable
fun PrepPastScreen(onBack: () -> Unit, onOpen: (String) -> Unit, model: PrepPastViewModel = hiltViewModel()) {
    val prep by model.prep.collectAsStateWithLifecycle()
    TitledScreen(stringResource(R.string.prep_past_title), onBack) {
        val data = prep ?: return@TitledScreen LoadingRow()
        val past = data.past
        if (past.isEmpty()) {
            return@TitledScreen EmptyState(
                R.drawable.ic_checklist,
                stringResource(R.string.prep_past_empty)
            )
        }
        SectionCard(spacing = 0.dp) {
            past.forEachIndexed { index, session ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val progress = data.tasksOf(session.id).progress()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onOpen(session.id) }
                        .heightIn(min = 64.dp)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            session.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Explanation(
                            stringResource(R.string.prep_past_arrival, session.checkinDate.dayInSentence())
                        )
                        if (progress.total > 0) {
                            Explanation(
                                stringResource(R.string.prep_past_done, progress.done, progress.total)
                            )
                        }
                    }
                    Icon(painterResource(R.drawable.ic_chevron), contentDescription = null)
                }
            }
        }
    }
}
