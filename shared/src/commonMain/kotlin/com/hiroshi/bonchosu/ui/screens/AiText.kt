package com.hiroshi.bonchosu.ui.screens

import com.hiroshi.bonchosu.ai.AiOutcome
import com.hiroshi.bonchosu.resources.Res
import com.hiroshi.bonchosu.resources.*
import org.jetbrains.compose.resources.StringResource

fun aiOutcomeText(o: AiOutcome): StringResource = when (o) {
    AiOutcome.DONE -> Res.string.ai_outcome_done
    AiOutcome.NOTHING_TO_DO -> Res.string.ai_outcome_nothing
    AiOutcome.OFF -> Res.string.ai_outcome_off
    AiOutcome.NO_KEY -> Res.string.ai_outcome_no_key
    AiOutcome.BAD_KEY -> Res.string.ai_outcome_bad_key
    AiOutcome.NO_CREDIT -> Res.string.ai_outcome_no_credit
    AiOutcome.NO_QUOTA -> Res.string.ai_outcome_no_quota
    AiOutcome.TRY_LATER -> Res.string.ai_outcome_busy
    AiOutcome.OFFLINE -> Res.string.ai_outcome_offline
    AiOutcome.SECURE_CONNECTION -> Res.string.ai_outcome_secure_connection
    AiOutcome.FAILED -> Res.string.ai_outcome_failed
}
