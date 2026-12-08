package com.nuvio.tv.livetv.sports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.jio.franklin.ui.components.FranklinButtonGroup
import com.jio.franklin.ui.components.FranklinButtonSize
import com.jio.franklin.ui.components.FranklinConnectedButton
import com.jio.franklin.ui.theme.FranklinShapes
import com.jio.franklin.ui.theme.FranklinTheme

/** The league's card sources; it remains one followed league with one row on My Sports. */
@Composable
internal fun SportsListingSourceChoices(
    source: SportsListingSource,
    modifier: Modifier = Modifier,
    onSelect: (SportsListingSource) -> Unit
) {
    val choices = listOf(
        SportsListingSource.SCHEDULE to "Scheduled events",
        SportsListingSource.GUIDE to "TV guide listings",
        SportsListingSource.BOTH to "Both"
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Event listings",
            style = FranklinTheme.typography.sectionTitle,
            color = FranklinTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        FranklinButtonGroup(Modifier.selectableGroup()) {
            choices.forEachIndexed { i, (choice, label) ->
                FranklinConnectedButton(
                    text = label,
                    position = FranklinShapes.groupPosition(i, choices.size),
                    selected = source == choice,
                    size = FranklinButtonSize.Compact,
                    onClick = { onSelect(choice) },
                    modifier = Modifier.semantics {
                        role = Role.RadioButton
                        selected = source == choice
                    }
                )
            }
        }
        Text(
            "Scheduled events come from the sports feeds; TV guide listings are extra events found in your guide. " +
                "Names you follow stay included.",
            style = FranklinTheme.typography.caption,
            color = FranklinTheme.colors.onSurfaceVariant,
            maxLines = 2,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}
