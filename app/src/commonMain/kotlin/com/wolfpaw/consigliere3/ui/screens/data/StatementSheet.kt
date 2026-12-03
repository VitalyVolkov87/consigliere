package com.wolfpaw.consigliere3.ui.screens.data

import com.wolfpaw.consigliere3.ui.kit.KitType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.Kop
import com.wolfpaw.consigliere3.core.imports.ImportLine
import com.wolfpaw.consigliere3.core.imports.ImportStatus
import com.wolfpaw.consigliere3.core.imports.StatementOptions
import com.wolfpaw.consigliere3.core.imports.importPreview
import com.wolfpaw.consigliere3.ui.AppState
import com.wolfpaw.consigliere3.ui.FileTransfer
import com.wolfpaw.consigliere3.ui.kit.Kit
import com.wolfpaw.consigliere3.ui.kit.KitButton
import com.wolfpaw.consigliere3.ui.kit.KitCard
import com.wolfpaw.consigliere3.ui.kit.KitLabel
import com.wolfpaw.consigliere3.ui.kit.KitTitle
import com.wolfpaw.consigliere3.ui.kit.rubText
import com.wolfpaw.consigliere3.ui.screens.money.ExplainSheet

/**
 * Импорт выписки банка: текст со вставки или файл Android.
 *
 * Экран ничего не пишет до нажатия кнопки. Предпросмотр показывает источник, набор строк, число новых,
 * повторных, спорных и ошибочных строк, суммы доходов и расходов. У каждой строки виден номер исходной
 * строки, у ошибки ещё и причина. Спорная строка получает выбор «Оставить обе» или «Пропустить».
 * Проверка повтора и запись живут в команде ядра, поэтому повторное нажатие не задваивает записи.
 */
@Composable
fun StatementSheet(state: AppState, onClose: () -> Unit) {
    val profile = state.profile ?: return
    val accounts = remember(profile.accounts) {
        profile.accounts.filter { !it.savings && it.currency == "RUB" }
    }
    var text by remember { mutableStateOf("") }
    var fileName by remember { mutableStateOf("") }
    var account by remember { mutableStateOf(accounts.firstOrNull()?.id) }
    var separator by remember { mutableStateOf<Char?>(null) }
    var shortYear by remember { mutableStateOf(false) }
    var keep by remember { mutableStateOf(emptySet<Int>()) }
    var allErrors by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var fileError by remember { mutableStateOf<String?>(null) }

    val incoming = FileTransfer.statementIncoming
    LaunchedEffect(incoming) {
        val picked = incoming ?: return@LaunchedEffect
        if (picked.error.isNotBlank()) {
            fileError = picked.error
        } else {
            text = picked.text
            fileName = picked.name
            keep = emptySet()
            message = null
            fileError = null
        }
        FileTransfer.statementIncoming = null
    }
    LaunchedEffect(accounts) {
        if (account == null || accounts.none { it.id == account }) account = accounts.firstOrNull()?.id
    }

    val options = StatementOptions(
        separator = separator,
        shortYear = shortYear,
        source = account?.v ?: "выписка",
        batch = if (fileName.isBlank()) "" else "файл " + fileName,
    )
    val preview = remember(text, profile, account, separator, shortYear, fileName, keep) {
        importPreview(text, profile, options, keep)
    }
    val chosenAccount = account?.let { id -> accounts.firstOrNull { it.id == id } }
    val sourceName = profile.accounts.firstOrNull { it.id.v == preview.source }?.name ?: preview.source
    val validLines = preview.lines.filter { it.row != null }
    val errors = preview.lines.filter { it.status == ImportStatus.ERROR }
    val disputed = preview.lines.filter { it.status == ImportStatus.DISPUTED }

    ExplainSheet("Импорт выписки", onClose) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Kit.BlockGap)) {
            KitCard {
                KitTitle("Что вставить")
                KitLabel("Дата;Сумма;Описание;Категория. Дата 15.11.2026 или 2026-11-15, расход со знаком минус.")
                BasicTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        keep = emptySet()
                        message = null
                        fileError = null
                    },
                    textStyle = TextStyle(color = Kit.Text, fontSize = KitType.Body.sp),
                    cursorBrush = SolidColor(Kit.Accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp)
                        .background(Kit.Bg, RoundedCornerShape(Kit.RadiusSmall))
                        .padding(10.dp)
                        .testTag("statement-text")
                        .semantics { contentDescription = "Строки выписки" },
                )
                FileTransfer.importStatement?.let { pick ->
                    Text(
                        "Открыть файл",
                        Modifier
                            .padding(top = 10.dp)
                            .clickable { fileError = null; pick() }
                            .testTag("statement-file"),
                        color = Kit.Accent,
                        fontSize = KitType.Body.sp,
                    )
                }
                fileError?.let {
                    Text(it, Modifier.padding(top = 6.dp), color = Kit.Warn, fontSize = KitType.Small.sp)
                }
            }

            KitCard {
                KitTitle("Куда записать")
                if (accounts.isEmpty()) {
                    KitLabel("Рублёвого счёта нет. Заведите счёт в «Данных» и вернитесь сюда.")
                } else {
                    ChoiceChips(
                        options = accounts,
                        selected = chosenAccount ?: accounts.first(),
                        label = { it.name },
                        tag = { "statement-account-" + it.id.v },
                        onPick = { account = it.id; keep = emptySet() },
                    )
                }
                KitLabel(
                    "Источник: " + sourceName + ". Набор: " + preview.batchLabel + ".",
                    Modifier.padding(top = 8.dp),
                )
            }

            if (text.isNotBlank()) {
                KitCard {
                    KitTitle("Как читать")
                    KitLabel("Разделитель")
                    ChoiceChips(
                        options = listOf(';', '\t', ','),
                        selected = preview.separator,
                        label = { if (it == ';') "точка с запятой" else if (it == '\t') "табуляция" else "запятая" },
                        tag = {
                            "statement-separator-" + when (it) {
                                ';' -> "semicolon"
                                '\t' -> "tab"
                                else -> "comma"
                            }
                        },
                        onPick = { separator = it; keep = emptySet() },
                    )
                    if (preview.separatorAmbiguous) {
                        Text(
                            "Разделитель неоднозначный: выберите тот, который даёт верные строки.",
                            Modifier.padding(top = 6.dp),
                            color = Kit.Warn,
                            fontSize = KitType.Small.sp,
                        )
                    }
                    KitLabel("Год в дате", Modifier.padding(top = 10.dp))
                    ChoiceChips(
                        options = listOf(false, true),
                        selected = shortYear,
                        label = { if (it) "две цифры (2000-2099)" else "полный год" },
                        tag = { if (it) "statement-short-year" else "statement-full-year" },
                        onPick = { shortYear = it; keep = emptySet() },
                    )
                }

                KitCard {
                    KitTitle("Прочитано")
                    val rejected = preview.rejectedFileType
                    if (rejected != null) {
                        Text(rejected, color = Kit.Warn, fontSize = KitType.Label.sp)
                    } else {
                        Text(
                            "Строк: " + validLines.size +
                                ", новых: " + preview.newCount +
                                ", повторных: " + preview.repeatCount +
                                ", спорных: " + preview.disputedCount +
                                ", ошибок: " + preview.errorCount,
                            color = Kit.Text,
                            fontSize = KitType.Body.sp,
                        )
                        Text(
                            "Доходы в файле: " + rubText(preview.income) + "\u00A0₽, расходы: " +
                                rubText(Kop(-preview.spend.v)) + "\u00A0₽",
                            Modifier.padding(top = 4.dp),
                            color = Kit.Muted,
                            fontSize = KitType.Label.sp,
                        )
                        validLines.take(6).forEach { line -> StatementLine(line) }
                        if (validLines.size > 6) KitLabel("Показаны первые шесть строк")
                    }
                }

                if (errors.isNotEmpty()) {
                    KitCard {
                        KitTitle("Ошибки")
                        KitLabel("Ошибочные строки не записываются. Исправьте текст или оставьте их как есть.")
                        val shown = if (allErrors) errors else errors.take(5)
                        shown.forEach { line ->
                            Text(
                                "Строка " + line.line + ": " + line.reason,
                                Modifier.padding(top = 4.dp),
                                color = Kit.Warn,
                                fontSize = KitType.Small.sp,
                            )
                        }
                        if (errors.size > 5) {
                            Text(
                                if (allErrors) "Свернуть" else "Показать все ошибки (" + errors.size + ")",
                                Modifier
                                    .padding(top = 6.dp)
                                    .clickable { allErrors = !allErrors }
                                    .testTag("statement-all-errors"),
                                color = Kit.Accent,
                                fontSize = KitType.Label.sp,
                            )
                        }
                    }
                }

                if (disputed.isNotEmpty()) {
                    KitCard {
                        KitTitle("Спорные строки")
                        KitLabel(
                            "Такая же дата, сумма и описание уже есть в другой записи. " +
                                "Если это отдельная покупка, оставьте обе.",
                        )
                        disputed.forEach { line ->
                            val row = line.row
                            if (row != null) {
                                Text(
                                    "Строка " + line.line + ": " + fullDate(row.date) + " · " +
                                        row.note.ifBlank { "без описания" } + " · " + rubText(row.amount) + "\u00A0₽",
                                    Modifier.padding(top = 8.dp),
                                    color = Kit.Text,
                                    fontSize = KitType.Label.sp,
                                )
                                ChoiceChips(
                                    options = listOf(true, false),
                                    selected = line.kept,
                                    label = { if (it) "Оставить обе" else "Пропустить" },
                                    tag = {
                                        if (it) "statement-keep-" + line.line else "statement-skip-" + line.line
                                    },
                                    onPick = { keepIt ->
                                        keep = if (keepIt) keep + line.line else keep - line.line
                                    },
                                )
                            }
                        }
                    }
                }
            }

            message?.let { Text(it, Modifier.fillMaxWidth(), color = Kit.Muted, fontSize = KitType.Label.sp) }

            KitButton(
                text = writeLabel(preview.writeCount),
                modifier = Modifier.fillMaxWidth().testTag("statement-save"), fullWidth = true,
            ) {
                val chosen = account
                when {
                    chosen == null -> message = "Выберите счёт записей"
                    preview.rejectedFileType != null -> message = preview.rejectedFileType
                    preview.writeCount == 0 -> message = "Новых строк нет"
                    else -> {
                        val outcome = state.importStatement(text, options, chosen, keep)
                        message = when {
                            outcome == null -> "Профиль не открыт"
                            outcome.written == 0 -> "Эти строки уже записаны"
                            else -> "Записано строк: " + outcome.written
                        }
                        keep = emptySet()
                        allErrors = false
                    }
                }
            }
            KitLabel("Записи появятся только после нажатия. Плановые строки и условия зарплаты не меняются.")
        }
    }
}

@Composable
private fun StatementLine(line: ImportLine) {
    val row = line.row ?: return
    val status = when (line.status) {
        ImportStatus.REPEAT -> "повтор" to Kit.Muted
        ImportStatus.DISPUTED -> "спорная" to Kit.Warn
        else -> "" to Kit.Green
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Строка " + line.line + ": " + fullDate(row.date),
                color = Kit.Muted,
                fontSize = KitType.Small.sp,
            )
            Text(
                row.note.ifBlank { "без описания" },
                color = Kit.Text,
                fontSize = KitType.Label.sp,
            )
            Text(
                row.category.ifBlank { "без категории" },
                color = Kit.Muted,
                fontSize = KitType.Small.sp,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(rubText(row.amount) + "\u00A0₽", color = if (row.amount.v < 0) Kit.Soft else Kit.Green, fontSize = KitType.Label.sp)
            if (status.first.isNotEmpty()) {
                Text(status.first, color = status.second, fontSize = KitType.Caption.sp)
            }
        }
    }
}

/** Дата полностью, с годом: разобранная строка не должна терять год при показе. */
private fun fullDate(d: Date): String =
    d.d.toString().padStart(2, '0') + "." + d.m.toString().padStart(2, '0') + "." + d.y

/** Кнопка записи по-русски: одна строка, две строки, пять строк. */
private fun writeLabel(count: Int): String = when {
    count <= 0 -> "Записывать нечего"
    count % 10 == 1 && count % 100 != 11 -> "Записать $count строку"
    count % 10 in 2..4 && count % 100 !in 12..14 -> "Записать $count строки"
    else -> "Записать $count строк"
}
