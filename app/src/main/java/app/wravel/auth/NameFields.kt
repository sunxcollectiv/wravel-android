//
//  NameFields.kt
//  wravel
//

package app.wravel.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.wravel.AppFont
import app.wravel.AppTextField
import app.wravel.appFieldCornerRadius
import app.wravel.semibold

/**
 * The names being typed into `NameFields`: the display name, and the legal name split
 * the way bookings print it. Blank parts are "" here; `legalName` turns them into null.
 */
data class NameDraft(
    val displayName: String = "",
    val firstName: String = "",
    val middleName: String = "",
    val lastName: String = "",
) {
    val legalName: LegalName get() = LegalName(first = firstName, middle = middleName, last = lastName)

    companion object {
        /** What the account has now, to edit. */
        fun of(user: User) = NameDraft(
            displayName = user.displayName,
            firstName = user.firstName.orEmpty(),
            middleName = user.middleName.orEmpty(),
            lastName = user.lastName.orEmpty(),
        )

        /** Keeps a draft across rotation and process death, for `rememberSaveable`. */
        val Saver: Saver<NameDraft, Any> = listSaver(
            save = { listOf(it.displayName, it.firstName, it.middleName, it.lastName) },
            restore = { NameDraft(it[0], it[1], it[2], it[3]) },
        )
    }
}

/**
 * The display name field, then the legal name in a box of its own: its label and why
 * it's asked for on the left, first, middle and last on the right. Used by sign-up and
 * the Account page's Profile page.
 *
 * The keyboard's Next steps through them in order. The last name field's action is
 * `lastImeAction`; `onLastAction` handles it, or, left null, Next moves on to the field
 * after these.
 */
@Composable
fun NameFields(
    names: NameDraft,
    onNamesChange: (NameDraft) -> Unit,
    modifier: Modifier = Modifier,
    lastImeAction: ImeAction = ImeAction.Next,
    onLastAction: (() -> Unit)? = null,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(nameFieldSpacing)) {
        AppTextField(
            text = names.displayName,
            onTextChange = { onNamesChange(names.copy(displayName = it)) },
            placeholder = "Display name",
            textStyle = AppFont.body.copy(textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
        )
        LegalNameBox(
            names = names,
            onNamesChange = onNamesChange,
            lastImeAction = lastImeAction,
            onLastAction = onLastAction,
            modifier = Modifier.padding(vertical = 4.dp),
        )
    }
}

/**
 * First, middle and last name as on a passport, which is how bookings print them.
 * Kept apart from the display name above: they're only for matching forwarded
 * bookings to this account. The label takes the left 40%, the fields stack on the
 * right 60%.
 */
@Composable
private fun LegalNameBox(
    names: NameDraft,
    onNamesChange: (NameDraft) -> Unit,
    lastImeAction: ImeAction,
    onLastAction: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(appFieldCornerRadius)
    Row(
        modifier = modifier
            .fillMaxWidth()
            // Translucent, so the box sits a step lighter than whatever page it's on.
            .background(Color.White.copy(alpha = 0.05f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(0.4f).padding(start = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Legal name (recommended)", style = AppFont.footnote.semibold)
            Text(
                "We use this to match forwarded bookings correctly to the right user.",
                style = AppFont.caption,
                color = LocalContentColor.current.copy(alpha = 0.6f),
            )
        }
        Column(Modifier.weight(0.6f), verticalArrangement = Arrangement.spacedBy(nameFieldSpacing)) {
            LegalNameField(names.firstName, { onNamesChange(names.copy(firstName = it)) }, "First")
            LegalNameField(names.middleName, { onNamesChange(names.copy(middleName = it)) }, "Middle")
            LegalNameField(
                names.lastName,
                { onNamesChange(names.copy(lastName = it)) },
                "Last",
                imeAction = lastImeAction,
                onAction = onLastAction,
            )
        }
    }
}

/** One part of the legal name. `onAction`, when given, handles its keyboard action. */
@Composable
private fun LegalNameField(
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    imeAction: ImeAction = ImeAction.Next,
    onAction: (() -> Unit)? = null,
) {
    AppTextField(
        text = text,
        onTextChange = onTextChange,
        placeholder = placeholder,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Words,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = if (onAction != null) KeyboardActions(onAny = { onAction() }) else KeyboardActions.Default,
    )
}

/** The gap between one name field and the next. */
private val nameFieldSpacing = 12.dp
