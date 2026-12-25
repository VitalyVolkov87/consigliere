package com.wolfpaw.consigliere.data

import com.wolfpaw.consigliere.core.Date
import com.wolfpaw.consigliere.core.Kop
import com.wolfpaw.consigliere.core.model.OneOffKind
import com.wolfpaw.consigliere.core.model.OpKind
import com.wolfpaw.consigliere.core.model.Profile

/**
 * Перенос профиля на схему 0.9 по ТЗ 2.0 §12.2 (B-757).
 *
 * Новой схемы для 0.9 нет и она не нужна: схема файла уже 68, а связи записей, поправки, источник
 * (`Op.source`) и порядок срезов (`Observation.date` + `recordedAt` + id) в модели есть. Поэтому
 * для файла схемы 68 преобразование тождественно: текст возвращается как есть, писать нечего.
 * Для файлов схем 51–67 план повторяет уже существующее чтение [ProfileCodec.decode] (миграции
 * `< 59` и `< 60` идут в памяти) и поднимает номер схемы до 68 штатным [ProfileCodec.encode].
 *
 * Здесь только чистая часть: чтение текста без записи, счётчики исходного профиля, проверка
 * дублей и отчёт о различиях. Резервная копия и атомарная замена файла живут в
 * `FinanceMigrationFiles` (javaMain); общий `FileProfileStore` не меняется.
 * Явный слой для боевого каталога (`profile.json` + `ops.jsonl`) живёт в `FinanceMigrationFiles`
 * и `FinanceMigrationDirectory` (javaMain): `FileProfileStore.financeMigrationPlan()` и
 * `FileProfileStore.migrateFinance()`; из `load()` миграция не запускается.
 *
 * Отчёт строится по исходному профилю ДО записи (после чтения кодеком), а `target` по профилю,
 * который получится после записи и повторного чтения. Оба счётчика показываются человеку.
 */
object FinanceMigration {
    /** Схема, в которую переносим: текущая схема файла. */
    const val TARGET_SCHEMA: Int = ProfileCodec.SCHEMA

    /** Дата покупки 28 декабря из контрольного перечня §12.2. */
    val PURCHASE_DATE: Date = Date(2026, 12, 28)

    /** Будущая запись, которая уже могла быть перенесена раньше: второй такой быть не должно. */
    const val OP_2 = "op-2"

    /** Счётчики профиля: по ним сверяют исходный профиль и результат миграции. */
    data class Counts(
        val accounts: Int = 0,
        /** Наблюдения остатков это «сверки» из ТЗ: 61 у профиля владельца. */
        val reconciliations: Int = 0,
        val jobs: Int = 0,
        val loans: Int = 0,
        val facts: Int = 0,
        /** Факты расчётных листков: «14 расчётных листков» §12.2. */
        val payslipFacts: Int = 0,
        /** Отдельные выплаты внутри фактов листков. */
        val payslipPayments: Int = 0,
        /** Закрытые части месяцев; при записи старые снимки прошлых месяцев чистящий кодек отбрасывает. */
        val closedParts: Int = 0,
        val ops: Int = 0,
        val oneOffs: Int = 0,
        val seriesVersions: Int = 0,
        val seriesExceptions: Int = 0,
        val transfers: Int = 0,
        val refunds: Int = 0,
        /** Покупки с датой 28.12.2026: записи [OpKind.SPEND] и разовые [OneOffKind.SPEND]. */
        val purchasesOnDec28: Int = 0,
        /** Сколько записей с идентификатором `op-2` уже есть. */
        val op2: Int = 0,
    )

    /** Одна покупка 28 декабря или запись `op-2`: откуда она и что в ней написано. */
    data class Record(
        val source: String,
        val id: String,
        val date: Date,
        val amount: Kop,
        val kind: String,
    )

    /**
     * План миграции. [migratedText] исходный текст для схемы 68 (тождественно) или текст схемы 68,
     * полученный штатным кодеком для старой схемы. [canWrite] ложен при [problem] или дублях:
     * мигрировать такой профиль автоматически нельзя, человек должен увидеть причину.
     * [requiresStoreWrite] отличает старую схему в каталоге с журналом: сам файл-выгрузку
     * `FinanceMigrationFiles.migrate` так не переносит, нужен явный `FileProfileStore.migrateFinance`.
     */
    data class Plan(
        val sourceSchema: Int?,
        val targetSchema: Int = TARGET_SCHEMA,
        val source: Counts? = null,
        val target: Counts? = null,
        val differences: List<String> = emptyList(),
        val duplicates: List<String> = emptyList(),
        val purchasesOnDec28: List<Record> = emptyList(),
        val op2: List<Record> = emptyList(),
        val needsWrite: Boolean = false,
        val canWrite: Boolean = false,
        val requiresStoreWrite: Boolean = false,
        val migratedText: String? = null,
        val problem: String? = null,
    ) {
        val hasDuplicates: Boolean get() = duplicates.isNotEmpty()
    }

    /**
     * Итог явной миграции рабочего каталога. Повторяет поля итога файлового слоя
     * (`FinanceMigrationDirectory.Outcome`, javaMain), но живёт в общем коде: приложение не видит
     * java.io. [plan] это отчёт ДО записи; [finalPlan] после успешной проверки или после
     * отката (тогда он снова про старую схему). [warning] это замечание штатного сохранения
     * (например, не сделалась дневная копия), а не отказ. [restored] значит, что файлы после
     * сбоя возвращены из снимка байт в байт.
     */
    data class Outcome(
        val plan: Plan,
        val written: Boolean = false,
        val backup: String? = null,
        val restored: Boolean = false,
        val warning: String? = null,
        val error: String? = null,
        val finalPlan: Plan? = null,
    ) {
        val ok: Boolean get() = error == null
    }

    /** План по тексту файла. Текст только читается: ни один байт здесь не записывается. */
    fun plan(text: String): Plan {
        val version = schemaVersionOf(text)
        if (version == null) {
            return failed(null, "в файле нет номера схемы: миграция такого файла не выполняется")
        }
        if (version > TARGET_SCHEMA) {
            return failed(version, "файл схемы $version новее известной $TARGET_SCHEMA: не читаем и не перезаписываем")
        }
        if (version < ProfileCodec.SCHEMA_MIN) {
            return failed(version, "файл схемы $version старше $ProfileCodec.SCHEMA_MIN: совместимого чтения нет")
        }
        val file = try {
            ProfileCodec.decode(text)
        } catch (e: Exception) {
            return failed(version, "файл не разбирается: ${e.message ?: "ошибка разбора"}")
        }
        return planOf(file, version, text)
    }

    /** План, когда файл уже прочитан: им пользуется и чтение папки с журналом записей. */
    fun planOf(file: ProfileFile, version: Int?, originalText: String): Plan {
        val sourceProfile = file.profile
        val duplicates = duplicatesOf(sourceProfile)
        val purchases = recordsOn(sourceProfile, PURCHASE_DATE)
        val op2 = sourceProfile.ops.filter { it.id.v == OP_2 }.map { recordOf("op", it) }

        if (version == TARGET_SCHEMA) {
            // Схема уже целевая: миграция тождественна, текст не трогаем.
            val counts = countsOf(sourceProfile)
            return Plan(
                sourceSchema = version,
                source = counts,
                target = counts,
                differences = emptyList(),
                duplicates = duplicates,
                purchasesOnDec28 = purchases,
                op2 = op2,
                needsWrite = false,
                canWrite = duplicates.isEmpty(),
                migratedText = originalText,
            )
        }

        val targetFile = try {
            ProfileCodec.decode(ProfileCodec.encode(file.copy(schemaVersion = TARGET_SCHEMA)))
        } catch (e: Exception) {
            return failed(version, "перенос в схему $TARGET_SCHEMA не собрался: ${e.message ?: "ошибка кодека"}")
                .copy(duplicates = duplicates, purchasesOnDec28 = purchases, op2 = op2)
        }
        val targetProfile = targetFile.profile
        val differences = ArrayList<String>()
        differences += "схема: $version → $TARGET_SCHEMA"
        if (sourceProfile.closedParts != targetProfile.closedParts) {
            differences += "снимки закрытых частей: ${sourceProfile.closedParts.size} → ${targetProfile.closedParts.size} " +
                "(старые снимки прошлых месяцев отброшены правилом записи; остатки и операции не меняются)"
        }
        var problem: String? = null
        // Всё, кроме снимков частей, обязано совпасть поле в поле: порядок, даты, версии условий, настройки.
        val sameExceptClosedParts = sourceProfile.copy(closedParts = targetProfile.closedParts) == targetProfile
        if (!sameExceptClosedParts) {
            problem = "перенос меняет данные профиля помимо снимков частей: запись остановлена"
            differences += "обнаружены изменения данных вне снимков частей"
        }
        val sameEnvelope = targetFile.appVersion == file.appVersion &&
            targetFile.savedAt == file.savedAt &&
            targetFile.profileId == file.profileId &&
            targetFile.profileName == file.profileName &&
            targetFile.opsJournal == file.opsJournal
        if (!sameEnvelope) {
            problem = problem ?: "перенос меняет конверт профиля: запись остановлена"
            differences += "обнаружены изменения конверта (версия приложения, время, номер или имя профиля)"
        }
        val targetCounts = countsOf(targetProfile)
        // Сверки, записи, факты, серии и будущая op-2 не должны появиться второй раз.
        if (targetCounts.reconciliations != countsOf(sourceProfile).reconciliations) {
            problem = problem ?: "миграция меняет число срезов"
        }
        val encoded = ProfileCodec.encode(file.copy(schemaVersion = TARGET_SCHEMA))
        return Plan(
            sourceSchema = version,
            source = countsOf(sourceProfile),
            target = targetCounts,
            differences = differences,
            duplicates = duplicates,
            purchasesOnDec28 = purchases,
            op2 = op2,
            needsWrite = true,
            canWrite = problem == null && duplicates.isEmpty(),
            migratedText = encoded,
            problem = problem,
        )
    }

    /** Счётчики профиля для отчёта «до» и «после». */
    fun countsOf(p: Profile): Counts = Counts(
        accounts = p.accounts.size,
        reconciliations = p.observations.size,
        jobs = p.jobs.size,
        loans = p.loans.size,
        facts = p.facts.size,
        payslipFacts = p.payslipFacts.size,
        payslipPayments = p.payslipFacts.sumOf { it.payments.size },
        closedParts = p.closedParts.size,
        ops = p.ops.size,
        oneOffs = p.oneOffs.size,
        seriesVersions = p.seriesVersions.size,
        seriesExceptions = p.seriesExceptions.size,
        transfers = p.ops.count { it.kind == OpKind.TRANSFER },
        refunds = p.ops.count { it.kind == OpKind.REFUND },
        purchasesOnDec28 = recordsOn(p, PURCHASE_DATE).size,
        op2 = p.ops.count { it.id.v == OP_2 },
    )

    /**
     * Повторы, которые нельзя молча оставлять: две записи с одним номером, две версии серии
     * с одной датой, два факта с одной ссылкой и датой, два листка за один месяц, одинаковая
     * выплата листка, одинаковые перевод или возврат. Наличие таких строк не даёт писать
     * автоматически: сначала человек должен понять, это повтор импорта или разные операции.
     */
    fun duplicatesOf(p: Profile): List<String> {
        val out = ArrayList<String>()
        p.ops.groupBy { it.id.v }.filter { it.value.size > 1 }.forEach { (id, list) ->
            out += "запись $id: ${list.size} раз"
        }
        p.seriesVersions.groupBy { it.seriesId.v to it.validFrom }.filter { it.value.size > 1 }.forEach { (key, list) ->
            out += "серия ${key.first} с ${key.second}: ${list.size} версий на одну дату"
        }
        p.seriesExceptions.groupBy { it.seriesId.v to it.originalDate }.filter { it.value.size > 1 }.forEach { (key, list) ->
            out += "исключение серии ${key.first} на ${key.second}: ${list.size} раз"
        }
        p.facts.groupBy { it.ref to it.date }.filter { it.value.size > 1 }.forEach { (key, list) ->
            out += "факт ${key.first} на ${key.second}: ${list.size} раз"
        }
        p.payslipFacts.groupBy { it.job.v to it.ym }.filter { it.value.size > 1 }.forEach { (key, list) ->
            out += "расчётный листок ${key.first} за ${key.second}: ${list.size} раз"
        }
        p.payslipFacts.forEach { pf ->
            pf.payments.groupBy { Triple(it.date, it.title, it.amount) }.filter { it.value.size > 1 }.forEach { (key, list) ->
                out += "расчётный листок ${pf.job.v} за ${pf.ym}: выплата листка «${key.second}» на ${key.first} ${list.size} раз"
            }
        }
        p.ops.filter { it.kind == OpKind.TRANSFER }
            .groupBy { Triple(it.date, it.account, it.to) to listOf(it.amount, it.fee) }
            .filter { it.value.size > 1 }.forEach { (key, list) ->
                out += "перевод ${key.first.first} ${key.first.second}→${key.first.third}: ${list.size} одинаковых"
            }
        p.ops.filter { it.kind == OpKind.REFUND }
            .groupBy { listOf(it.refundOf?.v, it.date.toString(), it.account.v, it.amount.v.toString()) }
            .filter { it.value.size > 1 }.forEach { (_, list) ->
                out += "возврат ${list.firstOrNull()?.id?.v}: ${list.size} одинаковых"
            }
        val op2 = p.ops.count { it.id.v == OP_2 }
        if (op2 > 0) {
            // Не дубль сам по себе, а отметка для отчёта: одна уже будущая запись это норма.
            // В список дублей попадает только вторая и далее (её уже назвал повтор номера выше).
            if (op2 > 1) out += "op-2: $op2 записи (ожидается одна)"
        }
        return out
    }

    /** Покупки 28 декабря и записи с id `op-2` для отчёта: где лежат, сколько и какие. */
    fun recordsOn(p: Profile, date: Date): List<Record> {
        val out = ArrayList<Record>()
        p.ops.filter { it.date == date && it.kind == OpKind.SPEND }.forEach { out += recordOf("op", it) }
        p.oneOffs.filter { it.date == date && it.kind == OneOffKind.SPEND }.forEach {
            out += Record("oneOff", it.id.v, it.date, it.amount, it.kind.name)
        }
        return out
    }

    private fun recordOf(source: String, op: com.wolfpaw.consigliere.core.model.Op): Record =
        Record(source, op.id.v, op.date, op.amount, op.kind.name)

    /** План-отказ: ни текста для записи, ни права писать. */
    fun failed(version: Int?, reason: String): Plan = Plan(
        sourceSchema = version,
        problem = reason,
        canWrite = false,
        needsWrite = false,
    )
}

/**
 * Хранилище, которое умеет явно перенести рабочий каталог на схему 0.9 (B-757).
 *
 * Отдельный интерфейс, а не методы [ProfileStore]: миграция каталога есть только у файлового
 * хранилища (`FileProfileStore`, javaMain). Вызывается только по явному действию человека;
 * из `load()` и из обычного сохранения миграция не запускается.
 */
interface FinanceMigrationStore {
    /** План только читает файлы: ни байты, ни хвост журнала не меняются. */
    fun financeMigrationPlan(): FinanceMigration.Plan

    /** Явный запуск: снимок, запись и откат при сбое. Ошибка это [FinanceMigration.Outcome.error]. */
    fun migrateFinance(): FinanceMigration.Outcome
}
