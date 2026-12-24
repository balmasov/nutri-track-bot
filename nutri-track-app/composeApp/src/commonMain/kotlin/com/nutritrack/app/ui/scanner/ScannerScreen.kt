package com.nutritrack.app.ui.scanner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.direct_failed
import com.nutritrack.app.resources.direct_failed_hint
import com.nutritrack.app.resources.direct_failed_hint_ingredient
import com.nutritrack.app.resources.direct_notice
import com.nutritrack.app.resources.direct_quick_add
import com.nutritrack.app.resources.direct_too_often
import com.nutritrack.app.resources.direct_try_again
import com.nutritrack.app.ui.addfood.QuickAddSheet
import com.nutritrack.shared.direct.LookupFallback
import com.nutritrack.shared.packs.PackOfferFor
import com.nutritrack.shared.packs.PackOfferKind
import com.nutritrack.app.ui.fooddb.PackOfferLine
import com.nutritrack.app.ui.fooddb.PackOfferSheet
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.action_cancel
import com.nutritrack.app.resources.ic_close
import com.nutritrack.app.resources.ic_flashlight_off
import com.nutritrack.app.resources.ic_flashlight_on
import com.nutritrack.app.resources.implausible_values_ml
import com.nutritrack.app.resources.scanner_add_from_label
import com.nutritrack.app.resources.scanner_allow
import com.nutritrack.app.resources.scanner_camera_off
import com.nutritrack.app.resources.scanner_camera_off_hint
import com.nutritrack.app.resources.scanner_camera_view
import com.nutritrack.app.resources.scanner_close
import com.nutritrack.app.resources.scanner_code_find
import com.nutritrack.app.resources.scanner_code_hint
import com.nutritrack.app.resources.scanner_code_label
import com.nutritrack.app.resources.scanner_code_wrong_check
import com.nutritrack.app.resources.scanner_code_wrong_length
import com.nutritrack.app.resources.scanner_enter_from_label
import com.nutritrack.app.resources.scanner_explain
import com.nutritrack.app.resources.scanner_implausible
import com.nutritrack.app.resources.scanner_implausible_values
import com.nutritrack.app.resources.scanner_looking
import com.nutritrack.app.resources.scanner_no_camera
import com.nutritrack.app.resources.scanner_not_found
import com.nutritrack.app.resources.scanner_notice
import com.nutritrack.app.resources.scanner_offline_only
import com.nutritrack.app.resources.scanner_open_settings
import com.nutritrack.app.resources.scanner_point
import com.nutritrack.app.resources.scanner_scan_again
import com.nutritrack.app.resources.scanner_title
import com.nutritrack.app.resources.scanner_torch_off
import com.nutritrack.app.resources.scanner_torch_on
import com.nutritrack.app.resources.scanner_type
import com.nutritrack.app.resources.scanner_type_button
import com.nutritrack.app.resources.scanner_unreachable
import com.nutritrack.app.resources.scanner_update_required
import com.nutritrack.app.resources.scanner_use_anyway
import com.nutritrack.app.ui.addfood.AmountSheet
import com.nutritrack.app.ui.addfood.AmountTarget
import com.nutritrack.app.ui.addfood.IngredientPicker
import com.nutritrack.app.ui.addfood.Logger
import com.nutritrack.app.ui.addfood.Opening
import com.nutritrack.app.ui.components.FoundationPreviews
import com.nutritrack.app.ui.components.NutriSnackbarHost
import com.nutritrack.app.ui.components.PreviewSurface
import com.nutritrack.app.ui.components.rememberUndoSnackbar
import com.nutritrack.app.ui.diary.nutrientsLine
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.barcode.BarcodeText
import com.nutritrack.shared.barcode.ScanOutcome
import com.nutritrack.shared.barcode.TypedBarcode
import com.nutritrack.shared.diary.model.DisplayUnit
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.food.model.PrepState
import com.nutritrack.shared.food.product.Product
import com.nutritrack.shared.food.product.ProductRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource

/**
 * The barcode scanner (UX foundation 3.4): the camera reads EAN-13, EAN-8, UPC-A and UPC-E by itself, and a code
 * read twice in a row is looked up (the phone, then our server in online mode). A product opens the amount sheet;
 * after Log the scanner stays open for the next one. A product nobody knows is added from its label, once, and is
 * found on the phone from then on.
 *
 * @param date the diary day to log to; null with a [picker]
 * @param picker the recipe's ingredient picker: a product is added to the recipe instead of the diary
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun ScannerScreen(date: LocalDate?, initialMeal: Meal, onClose: () -> Unit, picker: IngredientPicker? = null) {
    val app = LocalAppCore.current
    val permission = rememberCameraPermission()
    val state = remember { ScannerState(permission.access) }
    val scope = rememberCoroutineScope()
    val undo = rememberUndoSnackbar()
    val logger = remember(app, undo) { Logger(app, undo) }
    val unit by produceState(DisplayUnit.G) { value = app.io { profiles.get().displayUnit } }
    var torch by rememberSaveable { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var meal by rememberSaveable { mutableStateOf(initialMeal) }

    LaunchedEffect(permission.access) { state.onAccess(permission.access) }

    var quickAdd by rememberSaveable { mutableStateOf(false) }

    /** The last step (S5-02): Open Food Facts asked by the phone itself; the scanner keeps showing "Looking up". */
    fun lookUpDirectly(code: ScanCode) {
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                app.core.scanLookup.direct(code.gtin, code.digits.takeIf { code.typed }) { first -> state.onDirect(first) }
            }
            // A database could still know what Open Food Facts does not: the line stays under the result.
            val line = outcome !is ScanOutcome.Found && app.io { packOffers.canOffer(PackOfferFor.BARCODE) }
            state.onOutcome(code, outcome, if (line) PackOfferKind.LINE else PackOfferKind.NONE)
        }
    }

    fun lookUp(code: ScanCode) {
        scope.launch {
            val outcome = app.lookUp(code) { first -> state.onNetwork(first) }
            // Our server is not there (S5-02): the databases are offered when the phone has none with barcodes and
            // the offer is due; otherwise the lookup goes on to Open Food Facts, unless that is switched off.
            val serverDown = (outcome as? ScanOutcome.Unreachable)?.serverDown == true
            val next = app.io { lookupFallback.afterScan(serverDown) }
            if (next.direct) lookUpDirectly(code) else state.onOutcome(code, outcome, next.offer)
        }
    }

    val step = state.step
    if (step is ScannerStep.Label) {
        // The form fills the screen: the system Back key leaves it for the scanner, like its arrow, not the scanner.
        BackHandler(onBack = state::scanNext)
        AddFromLabelScreen(
            gtin = step.gtin,
            shownCode = BarcodeText.spaced(step.code.digits),
            prefill = step.prefill,
            forIngredient = picker != null,
            onSaved = state::onSaved,
            onBack = state::scanNext,
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(painterResource(Res.drawable.ic_close), stringResource(Res.string.scanner_close)) }
                },
                title = { Text(stringResource(Res.string.scanner_title)) },
                actions = {
                    if (state.cameraOn && hasTorch) {
                        IconButton(onClick = { torch = !torch }) {
                            Icon(
                                painterResource(if (torch) Res.drawable.ic_flashlight_off else Res.drawable.ic_flashlight_on),
                                stringResource(if (torch) Res.string.scanner_torch_off else Res.string.scanner_torch_on),
                            )
                        }
                    }
                    // Typing the code is always one tap away (UX foundation 3.4), also without the camera.
                    TextButton(onClick = state::openTyping) { TypeButtonLabel() }
                },
            )
        },
        snackbarHost = { NutriSnackbarHost() },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (state.cameraOn) {
                val cameraLabel = stringResource(Res.string.scanner_camera_view)
                BarcodeCamera(
                    torch = torch,
                    onFrame = { symbol -> state.onFrame(symbol)?.let(::lookUp) },
                    onTorchAvailable = { hasTorch = it },
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = cameraLabel },
                )
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.notice) ScannerCard { Text(stringResource(Res.string.scanner_notice), style = MaterialTheme.typography.bodyMedium) }
                if (state.directNotice) ScannerCard { Text(stringResource(Res.string.direct_notice), style = MaterialTheme.typography.bodyMedium) }
                StepCard(
                    step, state, permission,
                    onRetry = { state.retry()?.let(::lookUp) },
                    // A recipe's ingredient is a product with its weight: there is nothing to add quickly.
                    onQuickAdd = if (picker == null && date != null) ({ quickAdd = true }) else null,
                )
            }
        }
    }

    if (state.typing) {
        TypeBarcodeDialog(
            onFind = { lookUp(state.onTyped(it)) },
            onDismiss = state::closeTyping,
        )
    }

    state.offer?.let { reason ->
        PackOfferSheet(
            reason = reason,
            lookedUp = (step as? ScannerStep.Unreachable)?.let { BarcodeText.spaced(it.code.digits) },
            onEnd = { end ->
                val serverDown = (step as? ScannerStep.Unreachable)?.serverDown == true
                scope.launch {
                    when (app.io { lookupFallback.afterOffer(end, serverDown) }) {
                        // The databases arrived while the scanner waited: the same code again, now found on the phone.
                        LookupFallback.Step.AGAIN -> state.retry()?.let(::lookUp)
                        // "Not now", or the download cannot start: Open Food Facts is asked.
                        LookupFallback.Step.DIRECT -> state.direct()?.let(::lookUpDirectly)
                        else -> Unit
                    }
                }
            },
            onClose = state::closeOffer,
        )
    }

    if (quickAdd && date != null) {
        QuickAddSheet(
            initialMeal = meal,
            onLog = { values, m ->
                meal = m
                logger.quickAdd(values, m, date)
                quickAdd = false
                state.scanNext()
            },
            onDismiss = { quickAdd = false },
        )
    }

    if (step is ScannerStep.Result) {
        AmountSheet(
            target = AmountTarget.Food(step.product.ref, step.product.diaryName()),
            opening = Opening.Usual,
            initialMeal = meal,
            initialDate = date,
            unit = unit,
            onLog = { loaded, choice, m, day ->
                meal = m
                if (picker != null) {
                    val ref = loaded.product?.ref
                    val name = loaded.name
                    val grams = choice.weightGrams
                    if (ref != null && name != null && grams != null) logger.pick(picker, ref, name, grams)
                } else if (day != null) {
                    logger.log(loaded, choice, m, day)
                }
                // "Logged · Undo", and the scanner stays open for the next product.
                state.scanNext()
            },
            onDismiss = state::scanNext,
            forIngredient = picker != null,
            // The first direct lookup: the sheet comes up over the scanner's own line, so it says it too.
            notice = stringResource(Res.string.direct_notice).takeIf { state.directNoticeFor == step.code },
        )
    }
}

/** Looks [code] up off the main thread; [onNetwork] is told before our server is asked. */
private suspend fun AppCore.lookUp(code: ScanCode, onNetwork: (Boolean) -> Unit): ScanOutcome = withContext(Dispatchers.Default) {
    if (code.typed) {
        core.scanLookup.typed(TypedBarcode.Valid(code.digits), onNetwork)
    } else {
        core.scanLookup.scanned(code.gtin, onNetwork)
    }
}

@Composable
private fun TypeButtonLabel() {
    val label = stringResource(Res.string.scanner_type)
    Text(stringResource(Res.string.scanner_type_button), modifier = Modifier.semantics { contentDescription = label })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StepCard(
    step: ScannerStep,
    state: ScannerState,
    permission: CameraPermission,
    onRetry: () -> Unit = {},
    onQuickAdd: (() -> Unit)? = null,
) {
    val format = LocalFormatters.current
    when (step) {
        ScannerStep.Explain -> ScannerCard {
            Text(stringResource(Res.string.scanner_explain), style = MaterialTheme.typography.bodyLarge)
            Actions(
                primary = stringResource(Res.string.scanner_allow) to permission::request,
                secondary = stringResource(Res.string.scanner_type) to state::openTyping,
            )
        }
        ScannerStep.CameraOff -> ScannerCard {
            Text(stringResource(Res.string.scanner_camera_off), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(Res.string.scanner_camera_off_hint), style = MaterialTheme.typography.bodyMedium)
            Actions(
                primary = stringResource(Res.string.scanner_type) to state::openTyping,
                secondary = stringResource(Res.string.scanner_open_settings) to permission::openSettings,
            )
        }
        ScannerStep.NoCamera -> ScannerCard {
            Text(stringResource(Res.string.scanner_no_camera), style = MaterialTheme.typography.bodyLarge)
            Actions(primary = stringResource(Res.string.scanner_type) to state::openTyping)
        }
        ScannerStep.Scanning -> ScannerCard(live = true) {
            Text(stringResource(Res.string.scanner_point), style = MaterialTheme.typography.bodyLarge)
        }
        is ScannerStep.Looking -> ScannerCard(live = true) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(stringResource(Res.string.scanner_looking, BarcodeText.spaced(step.code.digits)), style = MaterialTheme.typography.bodyLarge)
            }
        }
        is ScannerStep.Result -> Unit // the amount sheet is up
        is ScannerStep.NotFound -> ScannerCard(live = true) {
            Text(stringResource(Res.string.scanner_not_found, BarcodeText.spaced(step.code.digits)), style = MaterialTheme.typography.titleMedium)
            LabelActions(state)
            if (step.offerLine) PackOfferLine(onClick = state::openOffer)
        }
        // The end of the road (S5-02): neither our server nor Open Food Facts answered.
        is ScannerStep.DirectFailed -> ScannerCard(live = true) {
            Text(
                stringResource(if (step.tooOften) Res.string.direct_too_often else Res.string.direct_failed),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(if (onQuickAdd != null) Res.string.direct_failed_hint else Res.string.direct_failed_hint_ingredient),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Actions(
                primary = stringResource(Res.string.scanner_add_from_label) to state::addFromLabel,
                secondary = onQuickAdd?.let { stringResource(Res.string.direct_quick_add) to it },
                third = stringResource(Res.string.direct_try_again) to onRetry,
            )
            if (step.offerLine) PackOfferLine(onClick = state::openOffer)
        }
        is ScannerStep.Unreachable -> ScannerCard(live = true) {
            Text(stringResource(Res.string.scanner_unreachable), style = MaterialTheme.typography.bodyLarge)
            LabelActions(state)
            if (step.offerLine) PackOfferLine(onClick = state::openOffer)
        }
        is ScannerStep.OfflineOnly -> ScannerCard(live = true) {
            Text(stringResource(Res.string.scanner_offline_only), style = MaterialTheme.typography.bodyLarge)
            LabelActions(state)
        }
        is ScannerStep.UpdateRequired -> ScannerCard(live = true) {
            Text(stringResource(Res.string.scanner_update_required), style = MaterialTheme.typography.bodyLarge)
            LabelActions(state)
        }
        is ScannerStep.Implausible -> ScannerCard(live = true) {
            Text(stringResource(Res.string.scanner_implausible), style = MaterialTheme.typography.titleMedium)
            Text(step.product.diaryName(), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(
                    if (step.product.volume) Res.string.implausible_values_ml else Res.string.scanner_implausible_values,
                    nutrientsLine(format, step.product.per100),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Actions(
                primary = stringResource(Res.string.scanner_enter_from_label) to state::addFromLabel,
                secondary = stringResource(Res.string.scanner_use_anyway) to state::useAnyway,
            )
        }
        is ScannerStep.Label -> Unit
    }
}

/** "Add from label" as the main action, "Scan again" beside it. */
@Composable
private fun LabelActions(state: ScannerState) {
    Actions(
        primary = stringResource(Res.string.scanner_add_from_label) to state::addFromLabel,
        secondary = stringResource(Res.string.scanner_scan_again) to state::scanAgain,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(
    primary: Pair<String, () -> Unit>,
    secondary: Pair<String, () -> Unit>? = null,
    third: Pair<String, () -> Unit>? = null,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = primary.second) { Text(primary.first) }
        if (secondary != null) OutlinedButton(onClick = secondary.second) { Text(secondary.first) }
        if (third != null) OutlinedButton(onClick = third.second) { Text(third.first) }
    }
}

/** A card over the camera view; [live] cards are read out by TalkBack when they change (the state of a scan). */
@Composable
private fun ScannerCard(live: Boolean = false, content: @Composable () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().then(if (live) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier)) {
        Column(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { content() }
    }
}

/** "123": the digits under the bars, checked before anything is looked up. */
@Composable
private fun TypeBarcodeDialog(onFind: (TypedBarcode.Valid) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val wrongLength = stringResource(Res.string.scanner_code_wrong_length)
    val wrongCheck = stringResource(Res.string.scanner_code_wrong_check)
    fun submit() {
        when (val parsed = TypedBarcode.parse(text)) {
            is TypedBarcode.Valid -> onFind(parsed)
            TypedBarcode.WrongLength -> error = wrongLength
            TypedBarcode.WrongCheckDigit -> error = wrongCheck
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.scanner_type)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { typed ->
                    text = typed.filter { it.isDigit() || it == ' ' || it == '-' }.take(MAX_TYPED)
                    error = null
                },
                label = { Text(stringResource(Res.string.scanner_code_label)) },
                supportingText = { Text(error ?: stringResource(Res.string.scanner_code_hint)) },
                isError = error != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onAny = { submit() }),
            )
        },
        confirmButton = { TextButton(onClick = ::submit, enabled = text.isNotBlank()) { Text(stringResource(Res.string.scanner_code_find)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

private const val MAX_TYPED = 20

@FoundationPreviews
@Composable
private fun ScannerCardsPreview() = PreviewSurface {
    val permission = object : CameraPermission {
        override val access = CameraAccess.ASK
        override fun request() = Unit
        override fun openSettings() = Unit
    }
    val code = ScanCode("012345678905", "12345678905", typed = false)
    val wrong = Product(
        ProductRef.off("12345678905"), "Hazelnut spread", null,
        FoodSource.OFF, 2, PrepState.AS_SOLD, "g",
        Nutrients(1200.0, 6.3, 57.0, 30.9), null, null,
    )
    val state = remember { ScannerState(CameraAccess.GRANTED) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ScannerCard { Text(stringResource(Res.string.scanner_notice), style = MaterialTheme.typography.bodyMedium) }
        StepCard(ScannerStep.Explain, state, permission)
        StepCard(ScannerStep.CameraOff, state, permission)
        StepCard(ScannerStep.Looking(code), state, permission)
        StepCard(ScannerStep.NotFound(code, code.gtin), state, permission)
        StepCard(ScannerStep.Unreachable(code, code.gtin), state, permission)
        StepCard(ScannerStep.DirectFailed(code, code.gtin), state, permission, onQuickAdd = {})
        StepCard(ScannerStep.OfflineOnly(code, code.gtin), state, permission)
        StepCard(ScannerStep.UpdateRequired(code, code.gtin), state, permission)
        StepCard(ScannerStep.Implausible(code, code.gtin, wrong), state, permission)
    }
}
