//
//  AccountView.kt
//  wravel
//

package app.wravel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NoAccounts
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.wravel.auth.ErrorBanner
import app.wravel.auth.LocalAuthStore
import app.wravel.auth.NameDraft
import app.wravel.auth.NameFields
import app.wravel.auth.User
import app.wravel.networking.APIClient
import app.wravel.networking.APIError
import app.wravel.networking.localizedDescription
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * The account page, pushed from the drawer: leads to the profile (display name and
 * legal name) and to deleting the account.
 */
@Composable
fun AccountView(
    /** Goes back to the trips screen. */
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showingProfile by remember { mutableStateOf(false) }
    var showingDelete by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize()) {
        ForegroundStyle(Color.appForeground) {
            Column(
                Modifier
                    .fillMaxSize()
                    .offlinePillAtBottom()
                    .coveredByPushedScreen(showingProfile || showingDelete)
            ) {
                PushedScreenBar(title = "Account", onBack = onBack)
                AccountSection(modifier = Modifier.padding(top = 16.dp)) {
                    AccountPageRow("Profile", icon = Icons.Outlined.AccountCircle, color = Color.appForeground) {
                        showingProfile = true
                    }
                }
                AccountSection {
                    AccountPageRow("Delete Account", icon = Icons.Outlined.Delete, color = Color.appError) {
                        showingDelete = true
                    }
                }
            }
        }

        PushedScreen(isPresented = showingProfile, onBack = { showingProfile = false }) {
            ProfileView(onBack = { showingProfile = false })
        }
        PushedScreen(isPresented = showingDelete, onBack = { showingDelete = false }) {
            DeleteAccountView(onBack = { showingDelete = false })
        }
    }
}

/** A row on the Account page that opens another page. */
@Composable
private fun AccountPageRow(title: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .plainClickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SymbolLabel(title, icon = icon, style = AppFont.body.semibold, color = color, spacing = 8.dp)
        Spacer(Modifier.weight(1f))
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Color.appForeground.copy(alpha = 0.5f),
            modifier = Modifier.size(scaledSymbolSize(AppFont.footnote, scale = 1.4f)),
        )
    }
}

/**
 * The profile page, pushed from Account: the display name and legal name, the same
 * fields as sign-up, with a button that saves them. It starts from the signed-in user
 * and follows it while nothing has been edited, so a refresh from the server shows up.
 */
@Composable
fun ProfileView(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val auth = LocalAuthStore.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    // What the account has, as last loaded or saved: the fields differ from it once edited.
    var saved by rememberSaveable(stateSaver = NameDraft.Saver) {
        mutableStateOf(auth.currentUser?.let { NameDraft.of(it) } ?: NameDraft())
    }
    // What's in the fields.
    var names by rememberSaveable(stateSaver = NameDraft.Saver) { mutableStateOf(saved) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var justSaved by remember { mutableStateOf(false) }
    val isEdited = names != saved

    fun load(user: User?) {
        user ?: return
        saved = NameDraft.of(user)
        names = saved
    }

    // A refresh from the server shows up, unless it would overwrite edits.
    val currentUser = auth.currentUser
    LaunchedEffect(currentUser) {
        if (!isEdited) load(currentUser)
    }

    fun save() {
        if (!isEdited || isSaving) return
        focusManager.clearFocus()
        errorMessage = null
        isSaving = true
        scope.launch {
            try {
                auth.updateProfile(names)
                // Show it as the server has it now (trimmed, blanks cleared).
                load(auth.currentUser)
                justSaved = true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                errorMessage = error.localizedDescription
            } finally {
                isSaving = false
            }
        }
    }

    ForegroundStyle(Color.appForeground) {
        Column(
            modifier
                .fillMaxSize()
                .offlinePillAtBottom()
        ) {
            PushedScreenBar(title = "Profile", onBack = onBack)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .tapOutsideDismissesKeyboard()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NameFields(
                    names = names,
                    onNamesChange = {
                        names = it
                        // Typing, not the reload after a save, clears the last result.
                        justSaved = false
                        errorMessage = null
                    },
                    lastImeAction = ImeAction.Done,
                    onLastAction = { focusManager.clearFocus() },
                )

                ErrorBanner(errorMessage)

                ProminentButton(
                    onClick = ::save,
                    enabled = isEdited && !isSaving,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Box(Modifier.defaultMinSize(minHeight = 32.dp), contentAlignment = Alignment.Center) {
                        when {
                            isSaving -> ProgressView()
                            justSaved && !isEdited -> SymbolLabel(
                                "Saved",
                                icon = Icons.Rounded.Check,
                                style = AppFont.body.bold,
                            )
                            else -> Text("Save", style = AppFont.body.bold)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Deleting the account. On opening it asks the server whether the account can go,
 * then shows what's in the way (if anything), the trips that go with it, the trips
 * they'd stay on as a guest, and the credits they'd lose, with a delete button that's
 * only active when nothing is in the way. It asks for the password before deleting.
 */
@Composable
fun DeleteAccountView(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    api: APIClient = APIClient.shared,
) {
    val scope = rememberCoroutineScope()

    var eligibility by remember { mutableStateOf<AccountAPI.DeletionEligibility?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }

    val load: suspend () -> Unit = load@{
        if (isLoading) return@load
        isLoading = true
        try {
            if (eligibility == null) errorMessage = null
            eligibility = api.send<AccountAPI.DeletionEligibility>(AccountAPI.deletionEligibility)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // A failed refresh keeps showing the last answer.
            if (eligibility == null) errorMessage = error.localizedDescription
        } finally {
            isLoading = false
        }
    }

    ForegroundStyle(Color.appForeground) {
        Column(
            modifier
                .fillMaxSize()
                .offlinePillAtBottom()
        ) {
            PushedScreenBar(title = "Delete Account", onBack = onBack)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val shown = eligibility
                val error = errorMessage
                when {
                    shown != null -> Refreshable(onRefresh = load, modifier = Modifier.fillMaxSize()) {
                        DeleteAccountContent(eligibility = shown, onDelete = { confirming = true })
                    }
                    error != null -> LoadFailed(message = error, onRetry = { scope.launch { load() } })
                    else -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ProgressView(controlSize = ControlSize.Large)
                        Text(
                            "Checking your account…",
                            style = AppFont.subheadline,
                            color = Color.appForeground.copy(alpha = 0.7f),
                        )
                    }
                }
            }
        }
    }

    // The password popup over a dimmed page; tapping outside closes it.
    DimmedPopup(isPresented = confirming, onClose = { confirming = false }) {
        DeleteAccountPopup(
            onClose = { confirming = false },
            onBlocked = {
                // A trip was added or changed since the check: show what's in the way now.
                confirming = false
                scope.launch { load() }
            },
        )
    }

    // Every time the page opens, so it reflects trips handed off since.
    LaunchedEffect(Unit) { load() }
}

/** The check couldn't be made: why, and a button to try again. */
@Composable
private fun LoadFailed(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.Warning, contentDescription = null, modifier = Modifier.size(40.dp))
        Text("Couldn't check your account", style = AppFont.title3.bold, textAlign = TextAlign.Center)
        Text(
            message,
            style = AppFont.subheadline,
            color = Color.appForeground.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
        )
        ProminentButton(onClick = onRetry, tint = Color.appBackground, modifier = Modifier.padding(top = 6.dp)) {
            Text("Try Again")
        }
    }
}

/**
 * The delete account page for a known eligibility, apart from loading it so the
 * previews can show each state.
 */
@Composable
fun DeleteAccountContent(
    eligibility: AccountAPI.DeletionEligibility,
    onDelete: () -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(bottom = 24.dp),
    ) {
        StatusHeader(eligibility, modifier = Modifier.padding(horizontal = 32.dp, vertical = 16.dp))

        if (eligibility.blockingTrips.isNotEmpty()) {
            AccountSection(
                header = "Deal with these trips first",
                footer = "Make someone else on the trip its owner, take them off it, or delete the trip, then come back here.",
            ) {
                eligibility.blockingTrips.forEachIndexed { index, trip ->
                    if (index > 0) AccountRowSeparator()
                    TripMembersRow(blocking = trip)
                }
            }
        }

        AccountSection(
            header = "Trips that will be deleted",
            footer = if (eligibility.tripsToDelete.isEmpty()) null else
                "You own these and no one else on them has a Wravel account, so they're deleted with yours, for everyone on them.",
        ) {
            if (eligibility.tripsToDelete.isEmpty()) {
                Text(
                    "No trips will be deleted",
                    style = AppFont.subheadline,
                    color = Color.appForeground.copy(alpha = 0.7f),
                    modifier = Modifier.padding(accountRowPadding),
                )
            } else {
                eligibility.tripsToDelete.forEachIndexed { index, trip ->
                    if (index > 0) AccountRowSeparator()
                    TripMembersRow(deleted = trip)
                }
            }
        }

        if (eligibility.tripsAsGuest.isNotEmpty()) {
            AccountSection(
                header = "Trips you'll stay on as a guest",
                footer = "You stay on these under your email, without an account, so the group can keep planning around you. Private items only you could see are deleted. Sign up again with the same email to rejoin them.",
            ) {
                eligibility.tripsAsGuest.forEachIndexed { index, trip ->
                    if (index > 0) AccountRowSeparator()
                    TripRefRow(trip = trip, icon = Icons.Outlined.NoAccounts, modifier = Modifier.padding(accountRowPadding))
                }
            }
        }

        AccountSection(
            header = "Credits",
            footer = if (eligibility.creditsBalanceCents > 0) "Your credit balance can't be cashed out or moved to another account." else null,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(accountRowPadding).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SymbolLabel("Credits you'll lose", icon = Icons.Rounded.CreditCard, style = AppFont.subheadline.semibold)
                Spacer(Modifier.weight(1f))
                Text(
                    formatCredits(cents = eligibility.creditsBalanceCents),
                    style = AppFont.subheadline.semibold.monospacedDigit,
                    color = if (eligibility.creditsBalanceCents > 0) Color.appError else Color.appForeground,
                )
            }
        }

        val canDelete = eligibility.canDelete
        Box(
            modifier = Modifier
                .padding(horizontal = accountSectionInset)
                .padding(top = 24.dp)
                .fillMaxWidth()
                .plainClickable(enabled = canDelete, onClick = onDelete)
                .background(
                    if (canDelete) Color.appError else Color.White.copy(alpha = 0.08f),
                    RoundedCornerShape(appFieldCornerRadius),
                )
                .padding(vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Delete Account",
                style = AppFont.body.semibold,
                color = if (canDelete) Color.White else Color.appForeground.copy(alpha = 0.4f),
            )
        }
        AccountSectionFooter(
            "Deleting your account is immediate and can't be undone.",
            modifier = Modifier.padding(horizontal = accountSectionInset + 16.dp).padding(top = 8.dp),
        )
    }
}

@Composable
private fun StatusHeader(eligibility: AccountAPI.DeletionEligibility, modifier: Modifier = Modifier) {
    val icon: ImageVector
    val tint: Color
    val title: String
    val detail: String
    if (eligibility.canDelete) {
        icon = Icons.Rounded.CheckCircle
        tint = Color.systemGreen
        title = "Your account can be deleted"
        detail = "Review what will be deleted below before you continue."
    } else {
        val count = eligibility.blockingTrips.size
        icon = Icons.Rounded.Warning
        tint = Color.appError
        title = "Your account can't be deleted yet"
        detail = if (count == 1) {
            "Other people with Wravel accounts are on a trip you own. So they don't lose it, you'll need to deal with it first."
        } else {
            "Other people with Wravel accounts are on $count trips you own. So they don't lose them, you'll need to deal with each one first."
        }
    }
    Column(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(44.dp))
        Text(title, style = AppFont.title3.bold, textAlign = TextAlign.Center)
        Text(
            detail,
            style = AppFont.subheadline,
            color = Color.appForeground.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Asks for the password, then deletes the account. On success the app signs out,
 * which takes the user back to sign in, so there's nothing to close.
 */
@Composable
fun DeleteAccountPopup(
    onClose: () -> Unit,
    /** Called when the server refuses because a trip still blocks the deletion. */
    onBlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val auth = LocalAuthStore.current

    var password by remember { mutableStateOf("") }
    var isDeleting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    /** Counts requests to focus the field, made once it can take focus again. */
    var focusRequests by remember { mutableIntStateOf(0) }

    val canDelete = password.isNotEmpty() && !isDeleting

    fun delete() {
        // Read from the state rather than `canDelete`, which is only as fresh as the
        // last composition, so two quick submits can't both go out.
        if (password.isEmpty() || isDeleting) return
        isDeleting = true
        errorMessage = null
        // On the app's scope, so closing the popup mid-request doesn't cancel a
        // deletion the server may already be carrying out.
        WravelApp.scope.launch {
            try {
                auth.deleteAccount(password = password)
                // Signed out: the app leaves for sign in.
            } catch (error: APIError.Server) {
                isDeleting = false
                when (error.status) {
                    409 -> onBlocked()
                    401 -> {
                        password = ""
                        errorMessage = "That password isn't right. Try again."
                        // Once the field is enabled again, or it can't take focus.
                        focusRequests++
                    }
                    else -> errorMessage = error.localizedDescription
                }
            } catch (error: Exception) {
                isDeleting = false
                errorMessage = error.localizedDescription
            }
        }
    }

    PopupCard(onClose = onClose, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SymbolLabel(
                "DELETE ACCOUNT",
                icon = Icons.Rounded.Delete,
                style = AppFont.caption.semibold.copy(letterSpacing = 1.sp),
                color = Color.appError,
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Delete your account for good?", style = AppFont.headline)
                Text(
                    "Your account, the trips listed on this page and your credits are deleted right away. This can't be undone.",
                    style = AppFont.subheadline,
                    color = Color.appForeground.copy(alpha = 0.7f),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Enter your password to confirm", style = formLabelStyle)
                AppTextField(
                    text = password,
                    onTextChange = {
                        password = it
                        // Once they start retyping; clearing the field after a wrong
                        // guess keeps the message.
                        if (it.isNotEmpty()) errorMessage = null
                    },
                    placeholder = "Password",
                    modifier = Modifier.focusRequester(focusRequester),
                    enabled = !isDeleting,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { delete() }),
                )
            }

            errorMessage?.let { message ->
                Text(message, style = AppFont.footnote, color = Color.appError)
            }

            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .requiresConnection()
                    .fillMaxWidth()
                    .plainClickable(enabled = canDelete) { delete() }
                    .background(
                        Color.appError.copy(alpha = if (canDelete || isDeleting) 1f else 0.4f),
                        RoundedCornerShape(appFieldCornerRadius),
                    )
                    .padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                // The title keeps the button's height while the spinner shows.
                Text(
                    "Delete Account",
                    style = AppFont.body.semibold,
                    color = if (isDeleting) Color.Transparent else Color.White,
                )
                if (isDeleting) ProgressView(tint = Color.White)
            }
        }
    }

    LaunchedEffect(focusRequests) {
        try {
            focusRequester.requestFocus()
        } catch (_: IllegalStateException) {
            // The popup has closed meanwhile.
        }
    }
}

// MARK: - Rows

/** The margin either side of the page's sections. */
private val accountSectionInset = 16.dp

/** The padding inside one of a section's rows. */
private val accountRowPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

/**
 * A group of rows on the account pages, like an inset grouped list section: an
 * optional header, the rows on a faint card over the dark backdrop, and an optional
 * footer.
 */
@Composable
private fun AccountSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier.padding(horizontal = accountSectionInset).padding(top = 20.dp)) {
        header?.let {
            Text(
                it,
                style = AppFont.subheadline.semibold,
                color = Color.appForeground.copy(alpha = 0.7f),
                modifier = Modifier.padding(start = 16.dp, bottom = 6.dp).semantics { heading() },
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(12.dp))
        ) {
            content()
        }
        footer?.let { AccountSectionFooter(it, modifier = Modifier.padding(horizontal = 16.dp).padding(top = 6.dp)) }
    }
}

@Composable
private fun AccountSectionFooter(text: String, modifier: Modifier = Modifier) {
    Text(text, style = AppFont.footnote, color = Color.appForeground.copy(alpha = 0.5f), modifier = modifier)
}

@Composable
private fun AccountRowSeparator() {
    ListSeparator(Modifier.padding(start = 16.dp))
}

/** A trip's title and dates beside an icon. */
@Composable
private fun TripRefRow(
    trip: DatedTrip,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = Color.appForeground,
) {
    Row(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).background(Color.White.copy(alpha = 0.1f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(trip.title, style = AppFont.subheadline.semibold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(trip.dateRangeText, style = AppFont.caption, color = Color.appForeground.copy(alpha = 0.5f))
        }
    }
}

/** A trip stopping the deletion, and why: who could take it over, or the server's words. */
@Composable
private fun TripMembersRow(blocking: AccountAPI.BlockingTrip) {
    val note = when (blocking.knownReason) {
        AccountAPI.BlockingTrip.Reason.RegisteredMembers -> {
            val count = blocking.registeredMembers.size
            if (count == 1) {
                "Someone with a Wravel account is on this trip and could become its owner:"
            } else {
                "$count people with Wravel accounts are on this trip and could become its owner:"
            }
        }
        // A reason this version doesn't know: the server's words for it.
        null -> blocking.message
    }
    val members = if (blocking.knownReason == null) emptyList() else blocking.registeredMembers
    TripMembersRow(trip = blocking, icon = Icons.Rounded.Lock, tint = Color.appError, note = note, members = members)
}

/** A trip that goes with the account, and the guests who lose it. */
@Composable
private fun TripMembersRow(deleted: AccountAPI.DeletedTrip) {
    val note = when (val count = deleted.guests.size) {
        0 -> null
        1 -> "1 guest without an account will lose this plan:"
        else -> "$count guests without an account will lose this plan:"
    }
    TripMembersRow(trip = deleted, icon = Icons.Outlined.Delete, note = note, members = deleted.guests)
}

/**
 * A trip with a note under it and the people it's about: why it blocks the deletion
 * and who could take it, or the guests who lose it.
 */
@Composable
private fun TripMembersRow(
    trip: DatedTrip,
    icon: ImageVector,
    note: String?,
    members: List<TripMember>,
    tint: Color = Color.appForeground,
) {
    Column(Modifier.fillMaxWidth().padding(accountRowPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TripRefRow(trip = trip, icon = icon, tint = tint)
        note?.let {
            Text(it, style = AppFont.footnote, color = Color.appForeground.copy(alpha = 0.7f))
        }
        members.forEach { member ->
            Row(
                modifier = Modifier.padding(start = 48.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MemberIdentity(member = member, currentUserId = null, modifier = Modifier.weight(1f))
                if (member.role == TripRole.Organizer) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Organizer",
                        style = AppFont.caption2.semibold,
                        modifier = Modifier
                            .background(Color.White.copy(alpha = 0.1f), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

// MARK: - Previews

private fun sampleEligibility(blocking: Boolean): AccountAPI.DeletionEligibility {
    fun member(id: String, name: String?, email: String, account: Boolean, role: TripRole = TripRole.Member) = TripMember(
        id = id,
        email = email,
        user = if (account) User(id = "u-$id", email = email, displayName = name ?: email, createdAt = Instant.now()) else null,
        role = role,
        displayName = name,
    )
    return AccountAPI.DeletionEligibility(
        canDelete = !blocking,
        creditsBalanceCents = 1250,
        blockingTrips = if (blocking) listOf(
            AccountAPI.BlockingTrip(
                id = "b1", title = "Tokyo 2027", startDate = "2027-03-10", endDate = "2027-03-20",
                reason = "registered_members", message = "",
                registeredMembers = listOf(
                    member("m1", "Alex Kim", "alex@example.com", account = true, role = TripRole.Organizer),
                    member("m2", "Jordan Lee", "jordan@example.com", account = true),
                ),
            ),
            AccountAPI.BlockingTrip(
                id = "b2", title = "Lisbon weekend", startDate = "2027-05-01", endDate = "2027-05-03",
                reason = "some_future_reason",
                message = "This trip has unpaid changes. Settle them before deleting your account.",
            ),
        ) else emptyList(),
        tripsToDelete = listOf(
            AccountAPI.DeletedTrip(id = "d1", title = "Solo hike", startDate = "2027-06-01", endDate = "2027-06-04"),
            AccountAPI.DeletedTrip(
                id = "d2", title = "Family reunion", startDate = "2027-07-10", endDate = "2027-07-14",
                guests = listOf(member("g1", "Grandma", "grandma@example.com", account = false)),
            ),
        ),
        tripsAsGuest = listOf(
            AccountAPI.TripRef(id = "l1", title = "Sam's birthday trip", startDate = "2027-02-14", endDate = "2027-02-16"),
        ),
    )
}

@Preview(name = "Blocked", heightDp = 1400)
@Composable
private fun DeleteAccountBlockedPreview() {
    AppTheme {
        ForegroundStyle(Color.appForeground) {
            Box(Modifier.background(Brush.tripsBackground)) {
                DeleteAccountContent(eligibility = sampleEligibility(blocking = true))
            }
        }
    }
}

@Preview(name = "Can delete", heightDp = 1000)
@Composable
private fun DeleteAccountCanDeletePreview() {
    AppTheme {
        ForegroundStyle(Color.appForeground) {
            Box(Modifier.background(Brush.tripsBackground)) {
                DeleteAccountContent(eligibility = sampleEligibility(blocking = false))
            }
        }
    }
}
