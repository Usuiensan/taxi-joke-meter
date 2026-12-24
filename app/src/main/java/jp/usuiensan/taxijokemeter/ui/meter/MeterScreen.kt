package jp.usuiensan.taxijokemeter.ui.meter

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import jp.usuiensan.taxijokemeter.data.meter.MAX_REIMBURSEMENT_YEN
import jp.usuiensan.taxijokemeter.data.meter.MeterController
import jp.usuiensan.taxijokemeter.data.meter.canInputReimbursement
import jp.usuiensan.taxijokemeter.data.meter.MeterRuntimeSnapshot
import jp.usuiensan.taxijokemeter.data.meter.CurrentLocationStatus
import jp.usuiensan.taxijokemeter.data.meter.ChargeProgressMode
import jp.usuiensan.taxijokemeter.domain.meter.DutyLifecycle
import jp.usuiensan.taxijokemeter.domain.meter.MeterAction
import jp.usuiensan.taxijokemeter.domain.meter.MeterMenu
import jp.usuiensan.taxijokemeter.domain.meter.MeterState
import jp.usuiensan.taxijokemeter.domain.model.RoadMode
import jp.usuiensan.taxijokemeter.domain.model.selectableRoadModes
import jp.usuiensan.taxijokemeter.domain.model.FareAdjustmentType
import jp.usuiensan.taxijokemeter.domain.location.LocationAccessState
import jp.usuiensan.taxijokemeter.domain.location.addressDisplay
import jp.usuiensan.taxijokemeter.data.meter.SafetyWarning
import jp.usuiensan.taxijokemeter.R
import java.time.LocalDateTime
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MeterBlack = Color(0xFF080B0E)
private val MeterBlue = Color(0xFF087FA5)
private val MeterWhite = Color(0xFFF0F1ED)
private val MeterRed = Color(0xFFE53B35)
private val DistanceGreen = Color(0xFF57B957)
private val TimeBlue = Color(0xFF2A9FD6)
private val IconBlack = Color(0xFF0A0A0A)
private val MeterLogicalWidth = 900.dp
private val MeterLogicalHeight = 400.dp
private val MeterSoftKeyHeight = 56.dp
private val MeterFontFamily = FontFamily(
    Font(R.font.biz_udpgothic_regular),
    Font(R.font.biz_udpgothic_bold, FontWeight.Bold),
)

internal enum class MeterLayoutOrientation { PORTRAIT, LANDSCAPE }

internal fun meterLayoutOrientation(widthDp: Float, heightDp: Float): MeterLayoutOrientation =
    if (widthDp < heightDp) MeterLayoutOrientation.PORTRAIT else MeterLayoutOrientation.LANDSCAPE

@Composable
fun MeterScreen(contentPadding: PaddingValues, runtime: MeterRuntimeSnapshot, controller: MeterController, onOpenFareSettings: () -> Unit = {}, onOpenDebug: () -> Unit = {}, onOpenReissue: () -> Unit = {}, locationAccess: LocationAccessState = LocationAccessState.LOCATION_READY, onRequestLocationPermission: () -> Unit = {}, onOpenAppSettings: () -> Unit = {}, onOpenLocationSettings: () -> Unit = {}, onShareReceipt: () -> Unit = {}, onShareSafetyReport: () -> Unit = {}, onOpenReport: () -> Unit = {}) {
    var passengerControlsVisible by rememberSaveable { mutableStateOf(false) }
    var reimbursementInputVisible by rememberSaveable { mutableStateOf(false) }
    // Draft lives above the portrait/landscape branch: the overlay is a
    // different composition instance per orientation, so state kept inside
    // it would be lost on rotation.
    var reimbursementDraft by rememberSaveable { mutableStateOf("") }
    val openReimbursementInput = {
        reimbursementDraft = if (runtime.tollChargesYen > 0L) runtime.tollChargesYen.toString() else ""
        reimbursementInputVisible = true
    }
    LaunchedEffect(runtime.meterState) {
        if (!canInputReimbursement(runtime.meterState)) reimbursementInputVisible = false
        if (runtime.meterState != MeterState.OCCUPIED) passengerControlsVisible = false
    }
    CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = MeterFontFamily)) {
        Box(
            modifier = Modifier.fillMaxSize().background(MeterBlack).padding(contentPadding).padding(10.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val orientation = meterLayoutOrientation(maxWidth.value, maxHeight.value)
                val isPortrait = orientation == MeterLayoutOrientation.PORTRAIT
                if (isPortrait) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        PortraitMeterLayout(
                            runtime, controller, passengerControlsVisible,
                            onTogglePassengerControls = { passengerControlsVisible = !passengerControlsVisible },
                            onOpenReimbursementInput = openReimbursementInput,
                            onOpenFareSettings = onOpenFareSettings,
                            onOpenDebug = onOpenDebug,
                            onOpenReissue = onOpenReissue,
                            onShareReceipt = onShareReceipt,
                            onShareSafetyReport = onShareSafetyReport,
                            onOpenReport = onOpenReport,
                        )
                        if (reimbursementInputVisible && canInputReimbursement(runtime.meterState)) {
                            ReimbursementInputOverlay(
                                fareTotalYen = (runtime.fareYen - runtime.tollChargesYen).coerceAtLeast(0L),
                                inputText = reimbursementDraft,
                                onInputTextChange = { reimbursementDraft = it },
                                isPortrait = true,
                                onDismiss = { reimbursementInputVisible = false },
                                onConfirm = { amount ->
                                    controller.setReimbursement(amount)
                                    reimbursementInputVisible = false
                                },
                            )
                        }
                        if (locationAccess == LocationAccessState.LOCATION_PERMISSION_NONE || locationAccess == LocationAccessState.PERMISSION_SETTINGS_REQUIRED || locationAccess == LocationAccessState.LOCATION_SERVICE_OFF) {
                            LocationRecoveryPanel(locationAccess, onRequestLocationPermission, onOpenAppSettings, onOpenLocationSettings, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
                        }
                    }
                } else {
                    val scale = minOf(
                        maxWidth.value / MeterLogicalWidth.value,
                        maxHeight.value / MeterLogicalHeight.value,
                    )
                    Box(
                        modifier = Modifier.requiredSize(MeterLogicalWidth, MeterLogicalHeight).graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                    ) {
                        LandscapeMeterLayout(
                            runtime, controller, passengerControlsVisible,
                            onTogglePassengerControls = { passengerControlsVisible = !passengerControlsVisible },
                            onOpenReimbursementInput = openReimbursementInput,
                            onOpenFareSettings = onOpenFareSettings,
                            onOpenDebug = onOpenDebug,
                            onOpenReissue = onOpenReissue,
                            onShareReceipt = onShareReceipt,
                            onShareSafetyReport = onShareSafetyReport,
                            onOpenReport = onOpenReport,
                        )
                        if (reimbursementInputVisible && canInputReimbursement(runtime.meterState)) {
                            ReimbursementInputOverlay(
                                fareTotalYen = (runtime.fareYen - runtime.tollChargesYen).coerceAtLeast(0L),
                                inputText = reimbursementDraft,
                                onInputTextChange = { reimbursementDraft = it },
                                isPortrait = false,
                                onDismiss = { reimbursementInputVisible = false },
                                onConfirm = { amount ->
                                    controller.setReimbursement(amount)
                                    reimbursementInputVisible = false
                                },
                            )
                        }
                        if (locationAccess == LocationAccessState.LOCATION_PERMISSION_NONE || locationAccess == LocationAccessState.PERMISSION_SETTINGS_REQUIRED || locationAccess == LocationAccessState.LOCATION_SERVICE_OFF) {
                            LocationRecoveryPanel(locationAccess, onRequestLocationPermission, onOpenAppSettings, onOpenLocationSettings, Modifier.align(Alignment.TopCenter).padding(top = 12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PortraitMeterLayout(
    runtime: MeterRuntimeSnapshot,
    controller: MeterController,
    passengerControlsVisible: Boolean,
    onTogglePassengerControls: () -> Unit,
    onOpenReimbursementInput: () -> Unit,
    onOpenFareSettings: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenReissue: () -> Unit,
    onShareReceipt: () -> Unit,
    onShareSafetyReport: () -> Unit,
    onOpenReport: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.width(96.dp)) {
                MeterStateLabel(stateLabel(runtime.meterState))
            }
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(currentSpeedLabel(runtime.latestSpeedMps), color = MeterWhite, fontSize = 15.sp, maxLines = 1, softWrap = false)
                Text(gpsAccuracyLabel(runtime.latestAccuracyMeters), color = MeterWhite, fontSize = 15.sp, maxLines = 1, softWrap = false)
            }
            if (showsDateTime(runtime.meterState, false)) {
                Text(LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm")), color = MeterWhite, fontSize = 20.sp, maxLines = 1, softWrap = false)
            }
        }
        if (showsDateTime(runtime.meterState, false)) {
            Text(
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy年 MM月 dd日（E）", Locale.JAPAN)),
                color = MeterWhite,
                fontSize = 18.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
        BalancePanel(Modifier.weight(1f).fillMaxWidth(), runtime, controller, passengerControlsVisible, onOpenReimbursementInput, isPortrait = true)
        PortraitSoftKeys(runtime, controller, onOpenFareSettings, onOpenDebug, onOpenReissue, onShareReceipt, onShareSafetyReport, onOpenReport, onTogglePassengerControls, onOpenReimbursementInput)
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                Triple("空車", MeterRed, MeterAction.EMPTY),
                Triple("実車", Color(0xFF2C9ED9), MeterAction.OCCUPIED),
                Triple("支払", MeterWhite, MeterAction.PAYMENT),
                Triple("合計", MeterWhite, MeterAction.TOTAL),
            ).forEachIndexed { index, (label, color, action) ->
                val enabled = rightKeyEnabled(runtime.meterState)[index]
                if (enabled) MeterButton(
                    label, color, Modifier.weight(1f).fillMaxHeight(),
                    if (color == MeterWhite) Color(0xFF1C2023) else MeterWhite,
                    size = 22.sp,
                    onClick = { controller.dispatch(action) },
                ) else Spacer(Modifier.weight(1f).fillMaxHeight())
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(48.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            roadModeButtonModes().forEach { mode ->
                MeterButton(
                    roadModeLabel(mode),
                    if (runtime.roadMode == mode) Color(0xFF35C75A) else Color(0xFF1C2023),
                    Modifier.weight(1f).fillMaxHeight(),
                    size = 20.sp,
                    onClick = { controller.setRoadMode(mode) },
                )
            }
        }
    }
}

@Composable
private fun LandscapeMeterLayout(
    runtime: MeterRuntimeSnapshot,
    controller: MeterController,
    passengerControlsVisible: Boolean,
    onTogglePassengerControls: () -> Unit,
    onOpenReimbursementInput: () -> Unit,
    onOpenFareSettings: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenReissue: () -> Unit,
    onShareReceipt: () -> Unit,
    onShareSafetyReport: () -> Unit,
    onOpenReport: () -> Unit,
) {
    MeterReferenceContent(runtime, controller, passengerControlsVisible, onTogglePassengerControls, onOpenFareSettings, onOpenDebug, onOpenReissue, onShareReceipt, onShareSafetyReport, onOpenReport, onOpenReimbursementInput)
}

@Composable
private fun MeterReferenceContent(
    runtime: MeterRuntimeSnapshot,
    controller: MeterController,
    passengerControlsVisible: Boolean,
    onTogglePassengerControls: () -> Unit,
    onOpenFareSettings: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenReissue: () -> Unit,
    onShareReceipt: () -> Unit,
    onShareSafetyReport: () -> Unit,
    onOpenReport: () -> Unit,
    onOpenReimbursementInput: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.width(84.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MeterStateLabel(stateLabel(runtime.meterState))
            Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(currentSpeedLabel(runtime.latestSpeedMps), color = MeterWhite, fontSize = 14.sp, maxLines = 1, softWrap = false)
                Text(gpsAccuracyLabel(runtime.latestAccuracyMeters), color = MeterWhite, fontSize = 14.sp, maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.weight(1f))
        }

        Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showsDateTime(runtime.meterState, false)) {
                MeterDateHeader()
            }
            BalancePanel(Modifier.weight(1f).fillMaxWidth(), runtime, controller, passengerControlsVisible, onOpenReimbursementInput, isPortrait = false)
            BottomControls(runtime, controller, onOpenFareSettings, onOpenDebug, onOpenReissue, onShareReceipt, onShareSafetyReport, onOpenReport, onTogglePassengerControls = onTogglePassengerControls, onOpenReimbursementInput = onOpenReimbursementInput)
        }

        Column(modifier = Modifier.width(92.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(
                Triple("空車", MeterRed, MeterAction.EMPTY),
                Triple("実車", Color(0xFF2C9ED9), MeterAction.OCCUPIED),
                Triple("支払", MeterWhite, MeterAction.PAYMENT),
                Triple("合計", MeterWhite, MeterAction.TOTAL),
            ).forEachIndexed { index, (label, color, action) ->
                val enabled = rightKeyEnabled(runtime.meterState)[index]
                if (enabled) MeterButton(
                    label, color, Modifier.weight(1f).fillMaxWidth(),
                    if (color == MeterWhite) Color(0xFF1C2023) else MeterWhite,
                    size = 28.sp,
                    onClick = { controller.dispatch(action) },
                ) else Spacer(Modifier.weight(1f).fillMaxWidth())
            }
            roadModeButtonModes().forEach { mode ->
                MeterButton(
                    roadModeLabel(mode),
                    if (runtime.roadMode == mode) Color(0xFF35C75A) else Color(0xFF1C2023),
                    Modifier.weight(1f).fillMaxWidth(),
                    size = 26.sp,
                    onClick = { controller.setRoadMode(mode) },
                )
            }
        }
    }
}

@Composable
private fun BalancePanel(modifier: Modifier, runtime: MeterRuntimeSnapshot, controller: MeterController, passengerControlsVisible: Boolean, onOpenReimbursementInput: () -> Unit, isPortrait: Boolean = false) {
    Box(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.TopStart,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (runtime.meterState == MeterState.EMPTY) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    CurrentLocationDisplay(runtime.currentLocation, Modifier.align(Alignment.TopStart).padding(8.dp))
                }
            } else if (runtime.meterState == MeterState.DEADHEAD) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    CurrentLocationDisplay(runtime.currentLocation, Modifier.align(Alignment.TopStart).padding(8.dp))
                    Text("回送中", color = MeterWhite, fontSize = 36.sp, modifier = Modifier.align(Alignment.Center))
                }
            } else if (runtime.meterState == MeterState.REST) {
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    CurrentLocationDisplay(runtime.currentLocation, Modifier.align(Alignment.TopStart).padding(8.dp))
                    RestDurationPanel(runtime.restStartedAt)
                }
            } else if (runtime.meterState == MeterState.PAYMENT || runtime.meterState == MeterState.TOTAL) {
                PaymentSummaryPanel(runtime, onOpenReimbursementInput, isPortrait)
            } else if (runtime.meterState == MeterState.OCCUPIED) {
                Column(Modifier.fillMaxWidth()) {
                    if (showsChargeProgressRail(runtime.meterState)) {
                        runtime.chargeProgress?.let { ChargeProgressRail(it.mode, it.fraction) }
                    }
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth().weight(1f)
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.55f to Color(0xFF07111B),
                                    1.0f to Color(0xFF075A9C),
                                ),
                            ),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        val fare = formatFareAmount(runtime.fareYen)
                        val sizing = fareDisplaySizing(MeterState.OCCUPIED, maxHeight.value, fare.number)
                        Column(
                            modifier = Modifier.align(Alignment.BottomEnd).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 10.dp),
                        ) {
                            Text(
                                "運賃",
                                color = MeterWhite,
                                fontSize = 20.sp,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.End,
                            ) {
                                AutoSizeMeterText(
                                    fare.number,
                                    modifier = Modifier.weight(1f).padding(end = 4.dp),
                                    color = MeterWhite,
                                    style = TextStyle(
                                        fontFamily = MeterFontFamily,
                                        fontSize = sizing.numberSp.sp,
                                        lineHeight = sizing.numberSp.sp * 1.08f,
                                        fontWeight = FontWeight.Light,
                                        fontFeatureSettings = "tnum",
                                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                                    ),
                                    textAlign = TextAlign.End,
                                    minFontSize = if (isPortrait) 36.sp else 48.sp,
                                )
                                Text(
                                    fare.unit,
                                    color = MeterWhite,
                                    style = TextStyle(
                                        fontFamily = MeterFontFamily,
                                        fontSize = sizing.unitSp.sp,
                                        lineHeight = sizing.unitSp.sp * 1.08f,
                                        fontFeatureSettings = "tnum",
                                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                )
                            }
                        }
                        if (isPortrait) {
                            if (passengerControlsVisible) {
                                // Full-width row: sharing a row with the info
                                // column squeezes the + button to zero width
                                // on narrow (320dp-class) screens.
                                Column(
                                    modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PassengerControls(runtime, controller, Modifier.fillMaxWidth())
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.End,
                                    ) {
                                        Text("経由地: ${runtime.waypointCount}件", color = MeterWhite, fontSize = 16.sp)
                                        if (runtime.pickupFeeApplied) Text("迎車料金: 適用済", color = MeterWhite, fontSize = 16.sp)
                                        if (runtime.tollChargesYen > 0L) Text("立替: ${runtime.tollChargesYen.formatYen()}円", color = MeterWhite, fontSize = 16.sp)
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().padding(8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Box(Modifier.weight(1f)) {
                                        CurrentLocationDisplay(runtime.currentLocation, Modifier)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("経由地: ${runtime.waypointCount}件", color = MeterWhite, fontSize = 16.sp)
                                        if (runtime.pickupFeeApplied) Text("迎車料金: 適用済", color = MeterWhite, fontSize = 16.sp)
                                        if (runtime.tollChargesYen > 0L) Text("立替: ${runtime.tollChargesYen.formatYen()}円", color = MeterWhite, fontSize = 16.sp)
                                    }
                                }
                            }
                        } else {
                            if (passengerControlsVisible) PassengerControls(runtime, controller, Modifier.align(Alignment.TopStart).padding(8.dp))
                            else CurrentLocationDisplay(runtime.currentLocation, Modifier.align(Alignment.TopStart).padding(8.dp))
                            Column(
                                Modifier.align(Alignment.TopEnd).padding(8.dp),
                                horizontalAlignment = Alignment.End,
                            ) {
                                Text("経由地: ${runtime.waypointCount}件", color = MeterWhite, fontSize = 22.sp)
                                if (runtime.pickupFeeApplied) Text("迎車料金: 適用済", color = MeterWhite, fontSize = 22.sp)
                                if (runtime.tollChargesYen > 0L) Text("立替: ${runtime.tollChargesYen.formatYen()}円", color = MeterWhite, fontSize = 22.sp)
                            }
                        }
                        runtime.safetyWarning?.takeIf { showsSafetyWarning(runtime.meterState) }?.let { SafetyWarningOverlay(it, Modifier.align(Alignment.TopCenter)) }
                    }
                }
            }
            if (showsChargeProgressRail(runtime.meterState)) {
                Spacer(Modifier.height(6.dp).fillMaxWidth().background(MeterWhite))
            }
        }
    }
}

@Composable
private fun PaymentSummaryPanel(runtime: MeterRuntimeSnapshot, onOpenReimbursementInput: () -> Unit, isPortrait: Boolean = false) {
    Column(Modifier.fillMaxWidth().then(if (isPortrait) Modifier.fillMaxHeight() else Modifier)) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().then(if (isPortrait) Modifier.weight(1f) else Modifier.height(150.dp)).background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0.0f to MeterBlack,
                    0.68f to MeterBlack,
                    1.0f to Color(0xFF075A9C),
                ),
            ),
        ) {
            val fare = formatFareAmount(runtime.fareYen)
            val sizing = fareDisplaySizing(runtime.meterState, maxHeight.value, fare.number)
            Column(
                modifier = Modifier.align(Alignment.BottomEnd).fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
            ) {
                Text(
                    "合計",
                    color = MeterWhite,
                    fontSize = 20.sp,
                    maxLines = 1,
                    softWrap = false,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.End,
                ) {
                    AutoSizeMeterText(
                        fare.number,
                        modifier = Modifier.weight(1f).padding(end = 4.dp),
                        color = MeterWhite,
                        style = TextStyle(fontFamily = MeterFontFamily, fontSize = sizing.numberSp.sp, lineHeight = sizing.numberSp.sp * 1.08f, fontWeight = FontWeight.Light, fontFeatureSettings = "tnum", platformStyle = PlatformTextStyle(includeFontPadding = true)),
                        textAlign = TextAlign.End,
                        minFontSize = if (isPortrait) 36.sp else 48.sp,
                    )
                    Text(
                        fare.unit,
                        color = MeterWhite,
                        style = TextStyle(fontFamily = MeterFontFamily, fontSize = sizing.unitSp.sp, lineHeight = sizing.unitSp.sp * 1.08f, fontFeatureSettings = "tnum", platformStyle = PlatformTextStyle(includeFontPadding = true)),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        val fareTotalYen = (runtime.fareYen - runtime.tollChargesYen).coerceAtLeast(0L)
        paymentSummaryRows(fareTotalYen, runtime.tollChargesYen).forEach { (label, value) ->
            PaymentDetailRow(
                label,
                value,
                onClick = if (canInputReimbursement(runtime.meterState) && label == "通行料他") onOpenReimbursementInput else null,
            )
        }
    }
}

@Composable
private fun PaymentDetailRow(label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().height(paymentSummaryRowHeightDp().dp).background(Color(0xFF4D5C64)).then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = MeterWhite, fontSize = paymentSummaryLabelFontSizeSp().sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        AutoSizeMeterText(
            value,
            modifier = Modifier.weight(1f),
            color = MeterWhite,
            style = TextStyle(fontSize = paymentSummaryValueFontSizeSp().sp, fontWeight = FontWeight.Bold),
            minFontSize = 18.sp,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun AutoSizeMeterText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    minFontSize: TextUnit = 48.sp,
    textAlign: TextAlign? = null,
) {
    var fontSize by remember(text, style.fontSize) { mutableStateOf(style.fontSize) }
    Text(
        text,
        modifier = modifier,
        color = color,
        style = style.copy(fontSize = fontSize),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        textAlign = textAlign,
        onTextLayout = { layoutResult ->
            if ((layoutResult.hasVisualOverflow || layoutResult.didOverflowWidth) && fontSize > minFontSize) {
                fontSize = (fontSize.value - 2f).coerceAtLeast(minFontSize.value).sp
            }
        },
    )
}

@Composable
private fun MeterStateLabel(text: String) {
    val shape = RoundedCornerShape(3.dp)
    val color = stateLabelColor(text)
    Box(
        Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 2.dp)
            .background(Brush.verticalGradient(listOf(color.copy(alpha = 0.92f), color)), shape)
            .border(1.dp, Color(0xFFB9E8F4), shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = MeterWhite, fontSize = 30.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

internal fun stateLabel(state: MeterState) = when (state) {
    MeterState.EMPTY -> "空車"
    MeterState.OCCUPIED -> "賃走"
    MeterState.PAYMENT -> "支払"
    MeterState.TOTAL -> "合計"
    MeterState.DEADHEAD -> "回送"
    MeterState.REST -> "休憩"
    MeterState.PICKUP -> "迎車"
}

internal fun emptyButtonAction(state: MeterState) = MeterAction.EMPTY

internal fun emptySoftKeyAction(label: String) = when (label) {
    "休憩" -> MeterAction.REST
    "迎車" -> MeterAction.PICKUP
    "回送" -> MeterAction.DEADHEAD
    else -> null
}

internal fun currentSpeedLabel(speedMps: Double?): String =
    speedMps?.takeIf(Double::isFinite)?.let { "%.0fkm/h".format(Locale.JAPAN, it * 3.6) } ?: "--km/h"

internal fun gpsAccuracyLabel(accuracyMeters: Double?): String =
    accuracyMeters?.takeIf { it.isFinite() && it >= 0.0 }?.let { "精度%.0fm".format(Locale.JAPAN, it) } ?: "精度--"

@Composable
private fun LocationRecoveryPanel(state: LocationAccessState, requestPermission: () -> Unit, openAppSettings: () -> Unit, openLocationSettings: () -> Unit, modifier: Modifier) {
    val (message, label, action) = when (state) {
        LocationAccessState.LOCATION_PERMISSION_NONE -> Triple("位置情報が必要です", "位置情報を許可", requestPermission)
        LocationAccessState.PERMISSION_SETTINGS_REQUIRED -> Triple("位置情報の許可が必要です", "設定を開く", openAppSettings)
        LocationAccessState.LOCATION_SERVICE_OFF -> Triple("位置情報がオフです", "位置情報をオン", openLocationSettings)
        else -> return
    }
    Column(modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 8.dp).background(Color(0xEE101417), RoundedCornerShape(4.dp)).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(message, color = MeterWhite, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        MeterButton(label, Color(0xFF2C9ED9), Modifier.fillMaxWidth().height(64.dp), size = 28.sp, onClick = action)
    }
}

internal fun showsCurrentLocation(state: MeterState) =
    state in setOf(MeterState.EMPTY, MeterState.OCCUPIED, MeterState.DEADHEAD, MeterState.REST)

internal fun showsDateTime(state: MeterState, beforeDeparture: Boolean) =
    beforeDeparture || state == MeterState.EMPTY || state == MeterState.DEADHEAD

private fun stateLabelColor(text: String) = when (text) {
    "空車" -> MeterRed
    "賃走", "回送" -> Color(0xFF2C9ED9)
    "支払" -> Color(0xFF35C75A)
    else -> MeterBlue
}

@Composable
private fun MeterDateHeader() {
    val now = LocalDateTime.now()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth()) {
            Text(now.format(DateTimeFormatter.ofPattern("HH:mm")), color = MeterWhite, fontSize = 24.sp, modifier = Modifier.align(Alignment.TopEnd))
        }
        Text(now.format(DateTimeFormatter.ofPattern("yyyy年 MM月 dd日（E）", Locale.JAPAN)), color = MeterWhite, fontSize = 25.sp)
    }
}

@Composable
private fun ChargeProgressRail(mode: ChargeProgressMode, fraction: Float) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(56.dp).background(MeterBlack),
        contentAlignment = Alignment.CenterStart,
    ) {
        val iconSize = 46.dp
        val iconBodySize = 32.dp
        val iconRadius = iconSize / 2
        val trackStart = iconRadius
        val trackEnd = (maxWidth - iconRadius).coerceAtLeast(trackStart)
        val geometry = chargeRailGeometry(trackStart.value, (trackEnd - trackStart).value, fraction)
        val density = LocalDensity.current
        Canvas(Modifier.fillMaxWidth().height(28.dp)) {
            val y = size.height / 2
            val progressColor = if (mode == ChargeProgressMode.TIME) TimeBlue else DistanceGreen
            val radius = 14f
            val trackStartX = with(density) { trackStart.toPx() }
            val trackEndX = with(density) { trackEnd.toPx() }
            val knobCenterX = with(density) { geometry.knobCenterX.dp.toPx() }
            drawRoundRect(MeterWhite, topLeft = Offset(trackStartX, y - radius), size = androidx.compose.ui.geometry.Size(trackEndX - trackStartX, radius * 2), cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius))
            drawRoundRect(progressColor, topLeft = Offset(trackStartX, y - radius), size = androidx.compose.ui.geometry.Size(with(density) { geometry.coloredProgressEndX.dp.toPx() } - trackStartX, radius * 2), cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius))
            drawRoundRect(MeterWhite, topLeft = Offset(with(density) { geometry.whiteRemainderStartX.dp.toPx() }, y - radius), size = androidx.compose.ui.geometry.Size(trackEndX - knobCenterX, radius * 2), cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius))
            for (index in 1 until 10) {
                val x = trackStartX + (trackEndX - trackStartX) * index / 10f
                drawLine(Color(0xFF647078), Offset(x, y - 8f), Offset(x, y + 8f), strokeWidth = 2f, cap = StrokeCap.Butt)
            }
        }
        Box(
            Modifier.requiredSize(iconSize)
                .graphicsLayer { translationX = with(density) { geometry.knobCenterX.dp.toPx() - iconRadius.toPx() } }
                .background(if (mode == ChargeProgressMode.TIME) TimeBlue else DistanceGreen, CircleShape)
                .border(2.dp, MeterBlack, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.foundation.Image(
                painter = painterResource(if (mode == ChargeProgressMode.TIME) jp.usuiensan.taxijokemeter.R.drawable.charge_time_clock else jp.usuiensan.taxijokemeter.R.drawable.charge_distance_wheel),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(IconBlack),
                modifier = Modifier.requiredSize(iconBodySize),
            )
        }
    }
}

internal data class ChargeRailGeometry(
    val knobCenterX: Float,
    val coloredProgressEndX: Float,
    val whiteRemainderStartX: Float,
)

internal fun chargeRailGeometry(trackStartX: Float, trackWidth: Float, fraction: Float): ChargeRailGeometry {
    val knobCenterX = trackStartX + trackWidth.coerceAtLeast(0f) * fraction.coerceIn(0f, 1f)
    return ChargeRailGeometry(knobCenterX, knobCenterX, knobCenterX)
}

internal data class FareAmountParts(val number: String, val unit: String)

internal fun formatFareAmount(yen: Long) = FareAmountParts(yen.formatYen(), "円")

internal data class FareDisplaySizing(val numberSp: Float, val unitSp: Float)

internal fun fareDisplaySizing(state: MeterState, availableHeightDp: Float, number: String): FareDisplaySizing {
    val base = (availableHeightDp * if (state == MeterState.OCCUPIED) 0.55f else 0.70f)
        .coerceIn(if (state == MeterState.OCCUPIED) 120f else 96f, if (state == MeterState.OCCUPIED) 150f else 132f)
    val digitScale = when {
        number.length <= 3 -> 1f
        number.length <= 5 -> 0.92f
        else -> 0.82f
    }
    val numberSp = base * digitScale
    return FareDisplaySizing(numberSp, numberSp * 0.4f)
}

internal fun roadModeButtonModes() = selectableRoadModes

internal fun roadModeLabel(mode: RoadMode) = when (mode) {
    RoadMode.GENERAL -> "一般"
    RoadMode.HIGHWAY1 -> "高速"
    RoadMode.HIGHWAY2 -> "高速"
}

internal fun showsSafetyWarning(state: MeterState) = true

@Composable
private fun SafetyWarningOverlay(warning: SafetyWarning, modifier: Modifier) {
    Box(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 30.dp)
            .background(Color(0xCC101417), RoundedCornerShape(4.dp)).padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(warning.text, color = MeterWhite, fontSize = 26.sp, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}

private fun Long.formatYen() = "%,d".format(this)

@Composable
private fun PassengerControls(runtime: MeterRuntimeSnapshot, controller: MeterController, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("人員", color = MeterWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        val canDecrease = runtime.passengerCount > 1
        MeterButton(
            "−",
            if (canDecrease) Color(0xFF2C9ED9) else Color(0xFF4D5C64),
            Modifier.width(60.dp).height(60.dp),
            size = 40.sp,
            onClick = if (canDecrease) ({ controller.changePassengerCount(runtime.passengerCount - 1) }) else null,
        )
        Text("${runtime.passengerCount}", color = MeterWhite, fontSize = 56.sp, fontWeight = FontWeight.Bold)
        val canIncrease = runtime.passengerCount < 9
        MeterButton(
            "+",
            if (canIncrease) Color(0xFF2C9ED9) else Color(0xFF4D5C64),
            Modifier.width(60.dp).height(60.dp),
            size = 40.sp,
            onClick = if (canIncrease) ({ controller.changePassengerCount(runtime.passengerCount + 1) }) else null,
        )
    }
}

@Composable
private fun CurrentLocationDisplay(location: jp.usuiensan.taxijokemeter.data.meter.CurrentLocationDisplayState, modifier: Modifier) {
    Column(modifier) {
        location.roadName?.let { Text(it, color = MeterWhite, fontSize = 26.sp) }
        val displayAddress = addressDisplay(location.areaText, location.facilityName)
        // 通り名と住所の間に空行一行分あける（どちらかだけのときは入れない）。
        if (location.roadName != null && displayAddress != null) Spacer(Modifier.height(26.dp))
        displayAddress?.let { Text(it, color = MeterWhite, fontSize = 24.sp) }
        location.facilityName?.takeIf { it != displayAddress && it != location.roadName }?.let { Text(it, color = MeterWhite, fontSize = 22.sp) }
        if (location.roadName == null && displayAddress == null && location.facilityName == null) Text(
            when (location.status) {
                CurrentLocationStatus.GPS_LOADING -> "位置情報を取得中…"
                CurrentLocationStatus.GEOCODING -> "住所を取得中…"
                CurrentLocationStatus.GEOCODE_UNAVAILABLE -> "住所を取得できません"
                CurrentLocationStatus.GPS_UNAVAILABLE -> "位置情報を取得できません"
                CurrentLocationStatus.AVAILABLE -> "住所を取得できません"
                CurrentLocationStatus.STOPPED -> "位置情報は停止中（出庫・実車で再開）"
            },
            color = MeterWhite, fontSize = 22.sp,
        )
    }
}

@Composable
private fun RestDurationPanel(startedAt: Instant?) {
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(startedAt) {
        while (startedAt != null) {
            now = Instant.now()
            kotlinx.coroutines.delay(60_000L)
        }
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("休憩時間", color = MeterWhite, fontSize = 30.sp)
        Text(formatRestDuration(startedAt, now), color = MeterWhite, fontSize = 52.sp, fontWeight = FontWeight.Bold)
    }
}

internal fun formatRestDuration(startedAt: Instant?, now: Instant): String {
    val minutes = startedAt?.let { Duration.between(it, now).toMinutes().coerceAtLeast(0) } ?: 0
    return "%d時間%02d分".format(minutes / 60, minutes % 60)
}

@Composable
private fun BottomControls(runtime: MeterRuntimeSnapshot, controller: MeterController, onOpenFareSettings: () -> Unit, onOpenDebug: () -> Unit, onOpenReissue: () -> Unit, onShareReceipt: () -> Unit, onShareSafetyReport: () -> Unit, onOpenReport: () -> Unit, onTogglePassengerControls: () -> Unit, onOpenReimbursementInput: () -> Unit) {
    val rows = if (runtime.meterState == MeterState.EMPTY) emptyMenuRows() else listOf(softKeySlots(runtime.meterState, runtime.menu == MeterMenu.EMPTY_MENU))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEachIndexed { index, label ->
                    val isRestRelease = runtime.meterState == MeterState.REST && label == "解除"
                    val slotModifier = Modifier.weight(1f).height(if (isRestRelease) 72.dp else MeterSoftKeyHeight)
                    if (label == null) {
                        Spacer(slotModifier)
                    } else {
                        MeterButton(
                            softKeyButtonText(runtime, label),
                            if (index == 0) Color(0xFFB6D744) else if (index == 1) Color(0xFF1AA4D1) else MeterWhite,
                            slotModifier,
                            if (index < 2) Color(0xFF16200C) else Color(0xFF1C2023),
                            size = if (isRestRelease) 28.sp else 26.sp,
                            onClick = softKeyClickHandler(runtime, controller, label, onOpenFareSettings, onOpenDebug, onOpenReissue, onShareReceipt, onShareSafetyReport, onOpenReport, onTogglePassengerControls, onOpenReimbursementInput),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PortraitSoftKeys(runtime: MeterRuntimeSnapshot, controller: MeterController, onOpenFareSettings: () -> Unit, onOpenDebug: () -> Unit, onOpenReissue: () -> Unit, onShareReceipt: () -> Unit, onShareSafetyReport: () -> Unit, onOpenReport: () -> Unit, onTogglePassengerControls: () -> Unit, onOpenReimbursementInput: () -> Unit) {
    val rows = portraitSoftKeyRows(runtime.meterState)
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { index, label ->
                    val isRestRelease = runtime.meterState == MeterState.REST && label == "解除"
                    val slotModifier = Modifier.weight(1f).height(if (isRestRelease) 64.dp else 52.dp)
                    MeterButton(
                        softKeyButtonText(runtime, label),
                        if (index == 0) Color(0xFFB6D744) else if (index == 1) Color(0xFF1AA4D1) else MeterWhite,
                        slotModifier,
                        if (index < 2) Color(0xFF16200C) else Color(0xFF1C2023),
                        size = if (isRestRelease) 24.sp else 20.sp,
                        onClick = softKeyClickHandler(runtime, controller, label, onOpenFareSettings, onOpenDebug, onOpenReissue, onShareReceipt, onShareSafetyReport, onOpenReport, onTogglePassengerControls, onOpenReimbursementInput),
                    )
                }
            }
        }
    }
}

private fun softKeyButtonText(runtime: MeterRuntimeSnapshot, label: String): String {
    val adjustmentOn = (label == "割増" && runtime.fareAdjustmentType == FareAdjustmentType.SURCHARGE) || (label == "割引" && runtime.fareAdjustmentType == FareAdjustmentType.DISCOUNT)
    return when {
        runtime.meterState == MeterState.EMPTY && label == "予約" -> reservationLabel(runtime.pendingReservation)
        runtime.meterState in setOf(MeterState.OCCUPIED, MeterState.PAYMENT) && label == "迎車" -> pickupFeeLabel(runtime.pickupFeeApplied)
        canInputReimbursement(runtime.meterState) && label == "立替" -> reimbursementLabel(runtime.tollChargesYen)
        adjustmentOn -> "$label ✓"
        else -> label
    }
}

private fun softKeyClickHandler(
    runtime: MeterRuntimeSnapshot,
    controller: MeterController,
    label: String,
    onOpenFareSettings: () -> Unit,
    onOpenDebug: () -> Unit,
    onOpenReissue: () -> Unit,
    onShareReceipt: () -> Unit,
    onShareSafetyReport: () -> Unit,
    onOpenReport: () -> Unit,
    onTogglePassengerControls: () -> Unit,
    onOpenReimbursementInput: () -> Unit,
): (() -> Unit)? = when {
    runtime.meterState == MeterState.EMPTY && emptySoftKeyAction(label) != null -> ({ controller.dispatch(emptySoftKeyAction(label)!!) })
    runtime.meterState == MeterState.EMPTY && label == "予約" -> ({ controller.toggleReservation() })
    runtime.meterState == MeterState.EMPTY && label == "回送" -> ({ controller.dispatch(MeterAction.DEADHEAD) })
    runtime.meterState == MeterState.EMPTY && label == "デバッグ" -> ({ controller.dispatch(MeterAction.BACK); onOpenDebug() })
    runtime.meterState == MeterState.EMPTY && label == "再発行" -> onOpenReissue
    runtime.meterState == MeterState.EMPTY && label == "レポート" -> onOpenReport
    runtime.meterState == MeterState.EMPTY && label == "運賃制" -> onOpenFareSettings
    runtime.meterState == MeterState.OCCUPIED && label == "人員" -> onTogglePassengerControls
    runtime.meterState == MeterState.OCCUPIED && label == "経由地" -> ({ controller.addWaypoint() })
    runtime.meterState in setOf(MeterState.OCCUPIED, MeterState.PAYMENT) && label == "迎車" -> ({ controller.togglePickupFee() })
    canInputReimbursement(runtime.meterState) && label == "立替" -> onOpenReimbursementInput
    runtime.meterState == MeterState.OCCUPIED && label == "割増" -> ({ controller.toggleFareAdjustment(FareAdjustmentType.SURCHARGE) })
    runtime.meterState == MeterState.OCCUPIED && label == "割引" -> ({ controller.toggleFareAdjustment(FareAdjustmentType.DISCOUNT) })
    runtime.meterState == MeterState.REST && label == "解除" -> ({ controller.dispatch(MeterAction.REST_RELEASE) })
    runtime.meterState == MeterState.DEADHEAD && label == "解除" -> ({ controller.dispatch(MeterAction.RELEASE) })
    runtime.meterState == MeterState.TOTAL -> totalShareCallback(label, onShareReceipt, onShareSafetyReport)
    else -> null
}

internal fun portraitSoftKeyRows(state: MeterState): List<List<String>> = when (state) {
    MeterState.EMPTY -> listOf(
        listOf("休憩", "迎車", "予約", "回送"),
        listOf("レポート", "再発行", "運賃制", "デバッグ"),
    )
    MeterState.OCCUPIED -> listOf(
        listOf("人員", "経由地", "迎車"),
        listOf("割増", "割引", "立替"),
    )
    MeterState.PAYMENT -> listOf(listOf("迎車", "立替"))
    MeterState.TOTAL -> listOf(listOf("レシート", "レポート", "立替"))
    MeterState.DEADHEAD -> listOf(listOf("解除"))
    MeterState.REST -> listOf(listOf("解除"))
    MeterState.PICKUP -> emptyList()
}

internal fun emptyMenuRows(): List<List<String?>> = listOf(
    listOf("休憩", "迎車", "予約", "回送", null),
    listOf("レポート", "再発行", "運賃制", "デバッグ", null),
)

internal fun reservationLabel(pending: Boolean) = if (pending) "予約 ✓" else "予約"
internal fun pickupFeeLabel(applied: Boolean) = if (applied) "迎車 ✓" else "迎車"
internal fun reimbursementLabel(amountYen: Long) = if (amountYen > 0L) "立替 ✓" else "立替"

internal fun appendReimbursementDigits(currentText: String, digits: String, maxYen: Long = MAX_REIMBURSEMENT_YEN): String {
    if (digits.isEmpty() || !digits.all(Char::isDigit)) return currentText
    val candidate = (currentText + digits).trimStart('0')
    if (candidate.isEmpty()) return ""
    val parsed = candidate.toLongOrNull() ?: return currentText
    return if (parsed <= maxYen) candidate else currentText
}

internal fun backspaceReimbursementDigit(currentText: String): String =
    if (currentText.isEmpty()) "" else currentText.dropLast(1)

internal fun parseReimbursementYen(text: String, maxYen: Long = MAX_REIMBURSEMENT_YEN): Long =
    text.toLongOrNull()?.coerceIn(0L, maxYen) ?: 0L

@Composable
private fun ReimbursementInputOverlay(
    fareTotalYen: Long,
    inputText: String,
    onInputTextChange: (String) -> Unit,
    isPortrait: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
) {
    val currentAmount = parseReimbursementYen(inputText)
    val keypadRows = listOf(
        listOf("7", "8", "9"),
        listOf("4", "5", "6"),
        listOf("1", "2", "3"),
        listOf("0", "00", "⌫"),
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xDD080B0E))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isPortrait) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .background(Color(0xFF141A1F), RoundedCornerShape(6.dp))
                    .border(2.dp, Color(0xFF4D5C64), RoundedCornerShape(6.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("立替入力", color = MeterWhite, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(76.dp)
                        .background(MeterBlack, RoundedCornerShape(4.dp))
                        .border(2.dp, Color(0xFF4D5C64), RoundedCornerShape(4.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    AutoSizeMeterText(
                        "${currentAmount.formatYen()}円",
                        color = MeterWhite,
                        style = TextStyle(
                            fontFamily = MeterFontFamily,
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        minFontSize = 24.sp,
                        textAlign = TextAlign.End,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("運賃料金計", color = MeterWhite, fontSize = 18.sp)
                        Text("${fareTotalYen.formatYen()}円", color = MeterWhite, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("合計", color = MeterWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("${(fareTotalYen + currentAmount).formatYen()}円", color = Color(0xFF35C75A), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    keypadRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().height(56.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            row.forEach { key ->
                                val isBackspace = key == "⌫"
                                MeterButton(
                                    text = key,
                                    background = if (isBackspace) Color(0xFF4D5C64) else MeterWhite,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    textColor = if (isBackspace) MeterWhite else Color(0xFF1C2023),
                                    size = 26.sp,
                                    onClick = {
                                        onInputTextChange(if (isBackspace) backspaceReimbursementDigit(inputText)
                                        else appendReimbursementDigits(inputText, key))
                                    },
                                )
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MeterButton("キャンセル", Color(0xFF4D5C64), Modifier.weight(1f).height(56.dp), MeterWhite, size = 18.sp, onClick = onDismiss)
                    MeterButton("クリア", MeterRed, Modifier.weight(1f).height(56.dp), MeterWhite, size = 20.sp, onClick = { onInputTextChange("") })
                    MeterButton("確定", Color(0xFF35C75A), Modifier.weight(1f).height(56.dp), MeterWhite, size = 22.sp, onClick = { onConfirm(currentAmount) })
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .width(760.dp)
                    .height(352.dp)
                    .background(Color(0xFF141A1F), RoundedCornerShape(6.dp))
                    .border(2.dp, Color(0xFF4D5C64), RoundedCornerShape(6.dp))
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("立替入力", color = MeterWhite, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .background(MeterBlack, RoundedCornerShape(4.dp))
                            .border(2.dp, Color(0xFF4D5C64), RoundedCornerShape(4.dp))
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        AutoSizeMeterText(
                            "${currentAmount.formatYen()}円",
                            color = MeterWhite,
                            style = TextStyle(
                                fontFamily = MeterFontFamily,
                                fontSize = 50.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                            minFontSize = 28.sp,
                            textAlign = TextAlign.End,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("運賃料金計", color = MeterWhite, fontSize = 20.sp)
                            Text("${fareTotalYen.formatYen()}円", color = MeterWhite, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("合計", color = MeterWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                            Text("${(fareTotalYen + currentAmount).formatYen()}円", color = Color(0xFF35C75A), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MeterButton("キャンセル", Color(0xFF4D5C64), Modifier.weight(1f).height(64.dp), MeterWhite, size = 22.sp, onClick = onDismiss)
                        MeterButton("クリア", MeterRed, Modifier.weight(1f).height(64.dp), MeterWhite, size = 24.sp, onClick = { onInputTextChange("") })
                        MeterButton("確定", Color(0xFF35C75A), Modifier.weight(1f).height(64.dp), MeterWhite, size = 26.sp, onClick = { onConfirm(currentAmount) })
                    }
                }
                Column(
                    modifier = Modifier.width(330.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    keypadRows.forEach { row ->
                        Row(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            row.forEach { key ->
                                val isBackspace = key == "⌫"
                                MeterButton(
                                    text = key,
                                    background = if (isBackspace) Color(0xFF4D5C64) else MeterWhite,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    textColor = if (isBackspace) MeterWhite else Color(0xFF1C2023),
                                    size = 30.sp,
                                    onClick = {
                                        onInputTextChange(if (isBackspace) backspaceReimbursementDigit(inputText)
                                        else appendReimbursementDigits(inputText, key))
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun softKeySlots(state: MeterState, emptyMenu: Boolean = false): List<String?> = when {
    state == MeterState.EMPTY -> emptyMenuRows().flatten()
    else -> when (state) {
    MeterState.OCCUPIED -> listOf("人員", "経由地", "迎車", "割増", "割引", "立替")
    MeterState.PAYMENT -> listOf("迎車", "立替", null, null, null)
    MeterState.TOTAL -> listOf("レシート", "レポート", "立替", null, null)
    MeterState.DEADHEAD -> listOf(null, null, null, null, "解除")
    MeterState.REST -> listOf(null, null, null, null, "解除")
    MeterState.PICKUP -> listOf(null, null, null, null, null)
    MeterState.EMPTY -> error("unreachable")
    }
}

internal fun softKeyLabels(state: MeterState) = softKeySlots(state).filterNotNull()

internal fun softKeyAction(state: MeterState, label: String) = when {
    state == MeterState.REST && label == "解除" -> MeterAction.REST_RELEASE
    state == MeterState.DEADHEAD && label == "解除" -> MeterAction.RELEASE
    else -> null
}

internal fun totalShareCallback(label: String, onReceipt: () -> Unit, onReport: () -> Unit): (() -> Unit)? = when (label) {
    "レシート" -> onReceipt
    "レポート" -> onReport
    else -> null
}

internal fun rightKeyEnabled(state: MeterState): List<Boolean> = when (state) {
    MeterState.EMPTY -> listOf(false, true, false, false, true, true, true)
    MeterState.OCCUPIED -> listOf(true, false, true, false, true, true, true)
    MeterState.PAYMENT -> listOf(false, true, false, true, true, true, true)
    MeterState.PICKUP -> listOf(true, true, false, false, true, true, true)
    MeterState.REST -> listOf(false, true, false, false, true, true, true)
    MeterState.TOTAL -> listOf(true, true, false, false, true, true, true)
    MeterState.DEADHEAD -> listOf(false, false, false, false, true, true, true)
}

internal fun paymentSummaryTitle(state: MeterState) = when (state) {
    MeterState.PAYMENT -> "支払"
    MeterState.TOTAL -> "合計"
    else -> ""
}

internal fun paymentSummaryRows(fareTotalYen: Long, tollTotalYen: Long = 0L) = listOf(
    "運賃料金計" to "${fareTotalYen.formatYen()}円",
    "通行料他" to "${tollTotalYen.formatYen()}円",
)

internal fun paymentSummaryRowHeightDp() = 60
internal fun paymentSummaryLabelFontSizeSp() = 30
internal fun paymentSummaryValueFontSizeSp() = 34

internal fun showsChargeProgressRail(state: MeterState) = state == MeterState.OCCUPIED

@Composable
private fun MeterButton(text: String, background: Color, modifier: Modifier = Modifier, textColor: Color = MeterWhite, size: androidx.compose.ui.unit.TextUnit = 17.sp, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(2.dp)
    val highlight = Color(
        red = background.red + (1f - background.red) * 0.35f,
        green = background.green + (1f - background.green) * 0.35f,
        blue = background.blue + (1f - background.blue) * 0.35f,
        alpha = background.alpha,
    )
    val shade = Color(background.red * 0.55f, background.green * 0.55f, background.blue * 0.55f, background.alpha)
    Box(modifier = modifier.then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)).shadow(8.dp, shape).background(Brush.verticalGradient(listOf(highlight, background, shade)), shape).border(2.dp, Color(0xFF273238), shape).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, color = textColor, fontWeight = FontWeight.Bold, fontSize = size, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
    }
}
