package com.poc.behavioralfraud.ui.screens.dev

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.poc.behavioralfraud.data.model.SessionType
import com.poc.behavioralfraud.data.model.StudyCondition
import com.poc.behavioralfraud.data.study.RawSessionSink
import com.poc.behavioralfraud.data.study.StudySessionConfig
import com.poc.behavioralfraud.data.study.StudySessionSpec
import com.poc.behavioralfraud.network.BackendClient
import com.poc.behavioralfraud.ui.components.IPayButton
import com.poc.behavioralfraud.ui.components.IPayButtonSize
import com.poc.behavioralfraud.ui.components.IPayButtonVariant
import com.poc.behavioralfraud.ui.components.IPayCard
import com.poc.behavioralfraud.ui.components.IPayCardVariant
import com.poc.behavioralfraud.ui.components.IPayChip
import com.poc.behavioralfraud.ui.components.IPayChipVariant
import com.poc.behavioralfraud.ui.components.IPayTextField
import com.poc.behavioralfraud.ui.components.IPayTopBar
import com.poc.behavioralfraud.ui.theme.IPayTheme
import kotlinx.coroutines.launch

/**
 * TASK-036 — Study Session control screen (Dev Menu, study flavor only).
 *
 * Operator workflow: pick who is holding the device (operatorId), which
 * profile the session targets, the session type and physical conditions —
 * then ARM and hand the device to the participant. The next completed
 * transfer consumes the spec ([StudySessionConfig] is one-shot).
 *
 * Label hygiene is enforced, not advised: GENUINE_* requires operator ==
 * target, IMPOSTOR_TRIAL requires operator != target — contradictions
 * disable the arm button. The impostor label itself is derived downstream
 * (operatorId != targetProfileUserId), never entered by hand.
 */
@Composable
fun StudySessionScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sink = remember { RawSessionSink(context.applicationContext, BackendClient()) }
    val scope = rememberCoroutineScope()

    var operatorId by remember { mutableStateOf("P01") }
    var targetId by remember { mutableStateOf("P01") }
    var sessionType by remember { mutableStateOf(SessionType.GENUINE_ENROLL) }
    var conditions by remember { mutableStateOf(setOf<StudyCondition>()) }
    var armedSpec by remember { mutableStateOf(StudySessionConfig.peek()) }
    var pendingCount by remember { mutableIntStateOf(sink.pendingCount()) }
    var syncing by remember { mutableStateOf(false) }

    // Compare on the canonical form the spec will actually store, so the UI
    // guard and the downstream (case-sensitive) impostor label never disagree.
    val opCanonical = operatorId.trim().uppercase()
    val targetCanonical = targetId.trim().uppercase()
    val sameUser = opCanonical == targetCanonical
    val labelConflict = when (sessionType) {
        SessionType.GENUINE_ENROLL, SessionType.GENUINE_VERIFY -> !sameUser
        SessionType.IMPOSTOR_TRIAL -> sameUser
        SessionType.ATTACK_SCRIPT, SessionType.PRODUCTION -> false
    }
    val inputsBlank = operatorId.isBlank() || targetId.isBlank()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(IPayTheme.colors.bgNeutralSecondary),
    ) {
        IPayTopBar(title = "Study Session", onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(IPayTheme.spacing.s16),
            verticalArrangement = Arrangement.spacedBy(IPayTheme.spacing.s12),
        ) {
            // ── Armed state ─────────────────────────────────────────────
            armedSpec?.let { spec ->
                IPayCard(variant = IPayCardVariant.Outlined, modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(IPayTheme.spacing.s4)) {
                        Text(
                            text = "ĐÃ ARM — phiên chuyển tiền tiếp theo sẽ mang nhãn:",
                            style = IPayTheme.typography.bodyEmphasizedMedium,
                            color = IPayTheme.colors.textSuccess,
                        )
                        Text(
                            text = "${spec.sessionType} · op=${spec.operatorId} → target=${spec.targetProfileUserId}" +
                                if (spec.conditions.isEmpty()) "" else " · ${spec.conditions.joinToString()}",
                            style = IPayTheme.typography.bodySmall,
                            color = IPayTheme.colors.textNeutralSecondary,
                        )
                        IPayButton(
                            text = "Huỷ arm",
                            onClick = {
                                StudySessionConfig.clear()
                                armedSpec = null
                            },
                            variant = IPayButtonVariant.Tertiary,
                            size = IPayButtonSize.Small,
                        )
                    }
                }
            }

            // ── Participants ────────────────────────────────────────────
            IPayTextField(
                value = operatorId,
                onValueChange = { operatorId = it },
                label = "Operator — ai đang cầm máy (P01..P25)",
                modifier = Modifier.fillMaxWidth(),
            )
            IPayTextField(
                value = targetId,
                onValueChange = { targetId = it },
                label = "Target profile — đối chiếu với profile của ai",
                modifier = Modifier.fillMaxWidth(),
            )

            // ── Session type ────────────────────────────────────────────
            SectionLabel("Session type")
            ChipFlowRow {
                listOf(
                    SessionType.GENUINE_ENROLL,
                    SessionType.GENUINE_VERIFY,
                    SessionType.IMPOSTOR_TRIAL,
                    SessionType.ATTACK_SCRIPT,
                ).forEach { type ->
                    IPayChip(
                        text = type.name,
                        onClick = { sessionType = type },
                        variant = if (sessionType == type) IPayChipVariant.Selected
                        else IPayChipVariant.Default,
                    )
                }
            }
            if (labelConflict) {
                Text(
                    text = if (sameUser) {
                        "IMPOSTOR_TRIAL cần operator ≠ target — nhãn impostor là hệ quả logic, không tick tay."
                    } else {
                        "GENUINE_* cần operator == target. Operator khác target là impostor trial."
                    },
                    style = IPayTheme.typography.bodySmall,
                    color = IPayTheme.colors.textBrandPrimary,
                )
            }

            // ── Conditions ──────────────────────────────────────────────
            SectionLabel("Conditions (tick các điều kiện thực tế)")
            ChipFlowRow {
                StudyCondition.entries.forEach { condition ->
                    IPayChip(
                        text = condition.name,
                        onClick = {
                            conditions = if (condition in conditions) conditions - condition
                            else conditions + condition
                        },
                        variant = if (condition in conditions) IPayChipVariant.Selected
                        else IPayChipVariant.Default,
                    )
                }
            }

            Spacer(Modifier.height(IPayTheme.spacing.s4))

            IPayButton(
                text = "Arm phiên study",
                onClick = {
                    val spec = StudySessionSpec.of(
                        operatorId = operatorId,
                        targetProfileUserId = targetId,
                        sessionType = sessionType,
                        conditions = conditions.toList(),
                    )
                    StudySessionConfig.arm(spec)
                    armedSpec = spec
                },
                enabled = !labelConflict && !inputsBlank,
                variant = IPayButtonVariant.Primary,
                size = IPayButtonSize.Large,
                modifier = Modifier.fillMaxWidth(),
            )

            // ── Raw session spool ───────────────────────────────────────
            IPayCard(variant = IPayCardVariant.Outlined, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Raw session spool",
                            style = IPayTheme.typography.bodyEmphasizedMedium,
                            color = IPayTheme.colors.textNeutralPrimary,
                        )
                        Text(
                            text = "$pendingCount phiên chưa upload",
                            style = IPayTheme.typography.bodySmall,
                            color = if (pendingCount > 0) IPayTheme.colors.textBrandPrimary
                            else IPayTheme.colors.textNeutralTertiary,
                        )
                    }
                    IPayButton(
                        text = if (syncing) "Đang sync…" else "Sync",
                        onClick = {
                            syncing = true
                            scope.launch {
                                pendingCount = sink.retryPending()
                                syncing = false
                            }
                        },
                        enabled = !syncing && pendingCount > 0,
                        variant = IPayButtonVariant.Secondary,
                        size = IPayButtonSize.Small,
                    )
                }
            }

            Text(
                text = "Quy trình: chọn nhãn → Arm → đưa máy cho participant chạy luồng chuyển tiền." +
                    " Spec chỉ dùng cho ĐÚNG MỘT phiên rồi tự xoá.",
                style = IPayTheme.typography.bodySmall,
                color = IPayTheme.colors.textNeutralTertiary,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = IPayTheme.typography.bodyEmphasizedMedium,
        color = IPayTheme.colors.textNeutralPrimary,
    )
}

/** Simple wrapping row for chips — avoids pulling in experimental FlowRow. */
@Composable
private fun ChipFlowRow(content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(IPayTheme.spacing.s8)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(IPayTheme.spacing.s8),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            content()
        }
    }
}
