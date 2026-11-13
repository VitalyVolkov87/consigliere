package com.wolfpaw.consigliere

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.wolfpaw.consigliere.core.*
import com.wolfpaw.consigliere.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Снимки экранов для сравнения с макетами: 390×844 dp, плотность 2. Имена — как у макетов.
 * Запуск в CI: gradle :app:desktopTest; файлы — папка app/build/shots (выкладываются артефактом сборки).
 */
class ShotsTest {
    private val out = File("build/shots").apply { mkdirs() }

    private fun shot(name: String, content: @Composable () -> Unit) = render(name, 1688, content)

    /** Высокий снимок: для листов, которые на обычном экране прокручиваются и обрезаются внизу. */
    private fun shotTall(name: String, content: @Composable () -> Unit) = render(name, 2600, content)

    private fun render(name: String, height: Int, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(780, height, Density(2f), content = content)
        try {
            scene.render(0)
            scene.render(500_000_000)
            val img = scene.render(1_000_000_000)
            File(out, "$name.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        } catch (e: Throwable) {
            File(out, "$name.error.txt").writeText(e.stackTraceToString())
        } finally { scene.close() }
    }

    /** Лист без навигации «Приложения»: для состояний, которые задаются параметрами листа. */
    private fun direct(content: @Composable () -> Unit): @Composable () -> Unit = {
        CompositionLocalProvider(LocalInter provides interFamily()) { Box(Modifier.fillMaxSize().background(C.bg)) { content() } }
    }

    private fun model(p: Profile = Demo.profile) = AppModel(null, { Demo.today }, p)

    private fun spend(p: Profile, id: String, amount: Long, cat: String, note: String, acc: String) =
        p.copy(ops = p.ops + Op(id, Demo.today, -rub(amount), acc, cat, note))

    @Test fun shots() {
        val demo = Demo.profile
        shot("Demo") { App(model(), UiState()) }
        shot("Main") { App(model(demo.copy(demo = false)), UiState()) }
        shot("MainPeriod") { App(model(demo.copy(demo = false)), UiState(part = 1)) }
        val small = spend(demo.copy(demo = false), "x1", 13_700, "Одежда и обувь", "Зимняя куртка", "Кредитка")
        shot("MainOverspend") { App(model(small), UiState(part = 1)) }
        val big = spend(demo.copy(demo = false), "x2", 16_400, "Техника", "Телевизор", "Кредитка")
        shot("MainOverspendBig") { App(model(big), UiState(part = 1)) }
        shot("MainAccounts") { App(model(demo.copy(demo = false)), UiState(sheet = SheetReq("accounts"))) }
        shot("AddSpend") { App(model(demo.copy(demo = false)), UiState(sheet = SheetReq("add:spend"))) }
        shot("AddIncome") { App(model(demo.copy(demo = false)), UiState(sheet = SheetReq("add:income"))) }
        shot("AddTransfer") { App(model(demo.copy(demo = false)), UiState(sheet = SheetReq("add:transfer"))) }
        shot("Payoff") { App(model(demo.copy(demo = false)), UiState(sheet = SheetReq("add:payoff"))) }
        shot("OpRegular") { App(model(demo.copy(demo = false)), UiState(part = 1, sheet = SheetReq("op", id = demo.ops.last().id))) }
        val m = model(demo.copy(demo = false))
        val internet = m.engine.fixed(YearMonth(2026, 11)).first { it.title == "Интернет" }
        shot("OpDelete") { App(m, UiState(part = 1, sheet = SheetReq("flow", flow = internet))) }
        shot("HowCalc") { App(model(demo.copy(demo = false)), UiState(sheet = SheetReq("howcalc", id = "-1"))) }
        shot("HowCalcPeriod") { App(model(demo.copy(demo = false)), UiState(part = 1, sheet = SheetReq("howcalc", id = "1"))) }
        val sal = m.engine.incomes(YearMonth(2026, 11)).first { it.title.startsWith("Зарплата") }
        shot("OpSalary") { App(m, UiState(part = 1, sheet = SheetReq("flow", flow = sal))) }
        val onb = listOf("OnbIncomes", "Onb1", "Onb2", "Onb3", "Onb4", "Onb5", "OnbOther", "Onb6", "Onb7", "Onb8", "OnbDone")
        onb.forEachIndexed { k, n -> shot(n) { App(model(), UiState(screen = "setup").also { it.onbStep = k; it.onbPreset = demo.copy(demo = false) }) } }
        // Сверка (макеты Reconcile1–5): у счетов разные даты прошлой сверки, как на макетах.
        val recOn = mapOf("Карта" to Date(2026, 10, 28), "Наличные" to Date(2026, 11, 2), "Вклад" to Date(2026, 11, 15), "Подушка" to Date(2026, 11, 1), "Кредитка" to Date(2026, 11, 10))
        val rec = demo.copy(demo = false, reconciledAt = Date(2026, 11, 15), reconciledOn = recOn)
        // Кешбэк 15 ноября по плану, плюс остатки введены 14-го: по расчёту он уже на карте.
        val recCb = rec.copy(balancesAt = Date(2026, 11, 14), side = rec.side + SideIncome("cb", "Кешбэк", rub(450), 15, 0, from = YearMonth(2026, 11), until = YearMonth(2026, 11)))
        val recOps = rec.copy(ops = rec.ops + Op("nc", Date(2026, 11, 17), -rub(1_000), "Карта", "Без категории", "Разное", inBalance = true))
        fun recShot(name: String, p: Profile, preset: ReconcilePreset, height: Int = 1688) = render(name, height) {
            CompositionLocalProvider(LocalInter provides interFamily()) {
                Box(Modifier.fillMaxSize().background(C.bg)) { val m = remember { model(p) }; ReconcileSheet(m, m.now(), {}, preset) }
            }
        }
        val allOk = setOf("Вклад", "Подушка", "Кредитка")
        val diffs = mapOf("Карта" to "30 050", "Наличные" to "3 500")
        recShot("Reconcile1", rec, ReconcilePreset())
        recShot("Reconcile2", recCb, ReconcilePreset(values = diffs, ok = allOk))
        recShot("Reconcile3", recCb, ReconcilePreset(step = 1, values = diffs, ok = allOk))
        // Тот же вопрос на высоком экране: видны «Разделить по дням» и «Готово» (на телефоне они под прокруткой).
        recShot("Reconcile3Tall", recCb, ReconcilePreset(step = 1, values = diffs, ok = allOk), height = 2800)
        // Отметка «ожидается» с прошлой сверки: кешбэк спрашивается первым, «Не будет» отменяет одно повторение.
        recShot("Reconcile3Await", recCb.copy(awaiting = setOf("side:cb@2026-11-15")), ReconcilePreset(step = 1, values = mapOf("Карта" to "31 900"), ok = setOf("Наличные") + allOk))
        recShot("Reconcile4", recCb, ReconcilePreset(step = 1, values = diffs, ok = allOk, splitOpen = true))
        recShot("Reconcile5", recCb, ReconcilePreset(step = 2, values = diffs, ok = allOk))
        // Лишние деньги: сначала возвращаются в «Без категории» части (1 000), остаток (500) — доход.
        val surplus = mapOf("Карта" to "33 400")
        recShot("Reconcile3Plus", recOps, ReconcilePreset(step = 1, values = surplus, ok = setOf("Наличные") + allOk))
        recShot("Reconcile5Plus", recOps, ReconcilePreset(step = 2, values = surplus, ok = setOf("Наличные") + allOk))
        shot("PlanLife") { App(model(demo.copy(demo = false)), UiState(tab = 1).also { it.planSet = 0 }) }
        listOf("PlanAll" to 1, "PlanLoans" to 2, "PlanSave" to 3, "PlanCapital" to 4, "PlanIncome" to 5).forEach { (n, k) ->
            shot(n) { App(model(demo.copy(demo = false)), UiState(tab = 1).also { it.planSet = k }) }
        }
        shot("Month") { App(model(demo.copy(demo = false)), UiState(tab = 1, sheet = SheetReq("month", id = "2026-11"))) }
        shot("Goals") { App(model(demo.copy(demo = false)), UiState(tab = 2)) }
        shot("PayoffStrategy") { App(model(demo.copy(demo = false)), UiState(tab = 2, sheet = SheetReq("strategy"))) }
        shot("Loan") { App(model(demo.copy(demo = false)), UiState(tab = 2, sheet = SheetReq("loan", id = "1"))) }
        shot("GoalEdit") { App(model(demo.copy(demo = false)), UiState(tab = 2, sheet = SheetReq("goal", id = "vac"))) }
        shot("GoalNew") { App(model(demo.copy(demo = false)), UiState(tab = 2, sheet = SheetReq("goal"))) }
        // Короткие части: вторая работа с авансом 28-го и зарплатой 11-го — в декабре пять частей, одна из них в один день.
        val two = demo.copy(demo = false, jobs = demo.jobs + Job("j2", "Вторая работа",
            listOf(JobTerms(from = Date(2026, 3, 1), salary = rub(30_000), advanceDay = 28, salaryDay = 11))))
        shot("MainShortDec") { App(model(two), UiState().also { it.monthShift = 1 }) }
        shot("MainShortDecPart") { App(model(two), UiState(part = 3).also { it.monthShift = 1 }) }
        shot("MainShortDecOneDay") { App(model(two), UiState(part = 1).also { it.monthShift = 1 }) }
        shot("MainOpen") { App(model(demo.copy(demo = false, backupAt = Demo.today)), UiState().also { it.topOpen = true }) }
        shot("MainPeriodOpen") { App(model(demo.copy(demo = false, backupAt = Demo.today)), UiState(part = 1).also { it.topOpen = true }) }
        shot("MainShortDecOpen") { App(model(two), UiState().also { it.monthShift = 1; it.topOpen = true }) }
        shot("MainShortNov") { App(model(two), UiState()) }
        val risky = demo.copy(demo = false, bills = demo.bills + Bill("big", "Ремонт", rub(40_000), 22, "Ремонт", from = YearMonth(2026, 11), until = YearMonth(2026, 11)) +
            Bill("c", "Кружок", rub(5_000), 21, "Дети", from = YearMonth(2026, 11), until = YearMonth(2026, 11), account = "Наличные"))
        shot("MainRadar") { App(model(risky), UiState()) }
        shot("Radar") { App(model(risky), UiState(sheet = SheetReq("radar"))) }
        shot("RadarCalm") { App(model(demo.copy(demo = false, backupAt = Demo.today)), UiState(sheet = SheetReq("radar"))) }
        shot("WhatIfBuy") { App(model(demo.copy(demo = false)), UiState(sheet = SheetReq("whatif", id = "16400:0"))) }
        shot("WhatIfPrepay") { App(model(demo.copy(demo = false)), UiState(sheet = SheetReq("whatif", id = "30000:1"))) }
        val changed = model(demo.copy(demo = false)).also { it.setPrepay(rub(25_000)) }
        shot("PlanChanged") { App(changed, UiState()) }
        shot("Search") { App(model(demo.copy(demo = false)), UiState(screen = "data", sheet = SheetReq("search"))) }
        shot("DataBillQuarter") { App(model(demo.copy(demo = false, bills = demo.bills + Bill("q", "Страховка", rub(3_000), 15, "Прочее", from = YearMonth(2026, 12), every = 3, account = "Наличные"))), UiState(screen = "data", sheet = SheetReq("bill", id = "q"))) }
        shot("Data") { App(model(demo.copy(demo = false)), UiState(screen = "data")) }
        shot("DataDemo") { App(model(), UiState(screen = "data")) }
        shot("DataBill") { App(model(demo.copy(demo = false)), UiState(screen = "data", sheet = SheetReq("bill", id = demo.bills.first().id))) }
        shot("DataBillNew") { App(model(demo.copy(demo = false)), UiState(screen = "data", sheet = SheetReq("bill"))) }
        shot("DataAccount") { App(model(demo.copy(demo = false)), UiState(screen = "data", sheet = SheetReq("account", account = "Вклад"))) }
        shot("DataAccountNew") { App(model(demo.copy(demo = false)), UiState(screen = "data", sheet = SheetReq("account"))) }
        shot("PlanAllDefault") { App(model(demo.copy(demo = false)), UiState(tab = 1)) }
        shot("PlanIncomeChip") { App(model(demo.copy(demo = false)), UiState(tab = 1).also { it.planSet = 5 }) }
        shot("Cushion") { App(model(demo.copy(demo = false)), UiState(tab = 2, sheet = SheetReq("cushion"))) }

        // Задача №2: история условий работы, изменение с даты, индексация, «Работаю с».
        val b15 = listOf(Bonus("Ежемесячная", 1500)); val b20 = listOf(Bonus("Ежемесячная", 2000))
        val history = Demo.job.copy(terms = listOf(
            JobTerms(Date(2024, 4, 15), rub(42_000), b15, 2000, 1600), JobTerms(Date(2025, 3, 1), rub(45_000), b15, 2000, 1600),
            JobTerms(Date(2026, 1, 1), rub(45_000), b20, 2000, 1600), JobTerms(Date(2026, 3, 1), rub(50_000), b20, 2000, 1600),
            JobTerms(Date(2027, 3, 1), rub(50_000), b20, 2000, 2000),
        ), startedAt = Date(2024, 4, 15))
        val worked = demo.copy(demo = false, jobs = listOf(history))
        shot("Work") { App(model(worked), UiState(screen = "data", sheet = SheetReq("work", id = "job"))) }
        shot("WorkNoStart") { App(model(demo.copy(demo = false)), UiState(screen = "data", sheet = SheetReq("work", id = "job"))) }
        shot("WorkHistory") { App(model(worked), UiState(screen = "data", sheet = SheetReq("workhist", id = "job"))) }
        val indexedJob = history.indexedFrom(Date(2026, 12, 1), 500)
        shot("WorkHistoryIndexed") { App(model(demo.copy(demo = false, jobs = listOf(indexedJob))), UiState(screen = "data", sheet = SheetReq("workhist", id = "job"))) }
        shot("WorkChange") { App(model(worked), UiState(screen = "data", sheet = SheetReq("workchange", id = "job"))) }
        shot("WorkChangeFilled", direct { WorkChangeSheet(model(worked), history, {}, date0 = Date(2026, 11, 15), salary0 = "60 000") })
        shot("WorkIndex") { App(model(worked), UiState(screen = "data", sheet = SheetReq("workindex", id = "job"))) }
        shot("WorkIndexFilled", direct { WorkIndexSheet(model(worked), history, {}, pct0 = "5") })

        // Задача №3: календарь с отметками, листок зарплаты и расчёт больничного.
        val calJob = Demo.job.copy(
            sick = listOf(SickLeave(Date(2026, 11, 9), Date(2026, 11, 13))),
            unpaid = listOf(UnpaidLeave(Date(2026, 11, 16), Date(2026, 11, 17))),
            overtime = listOf(Overtime(Date(2026, 11, 19), 150)),
            seniorityMonths = 120,
        )
        val sickProfile = demo.copy(demo = false, jobs = listOf(calJob))
        val sickModel = model(sickProfile)
        shot("WorkCal") { App(sickModel, UiState(screen = "data", sheet = SheetReq("workcal", id = "job", date = Date(2026, 11, 1)))) }
        shot("WorkCalDaySick", direct { WorkCalSheet(sickModel, calJob, {}, month0 = YearMonth(2026, 11), pick0 = Date(2026, 11, 10)) })
        shot("WorkCalDayOvertime", direct { WorkCalSheet(sickModel, calJob, {}, month0 = YearMonth(2026, 11), pick0 = Date(2026, 11, 19)) })
        shot("WorkCalDayNew", direct { WorkCalSheet(sickModel, calJob, {}, month0 = YearMonth(2026, 11), pick0 = Date(2026, 11, 20)) })
        shot("WorkSeniority") { App(sickModel, UiState(screen = "data", sheet = SheetReq("work", id = "job"))) }
        val novSalary = sickModel.engine.incomes(YearMonth(2026, 12)).first { it.ref.startsWith("salary") }
        shot("SalarySick") { App(sickModel, UiState(sheet = SheetReq("flow", flow = novSalary))) }
        val sickFlow = sickModel.engine.incomes(YearMonth(2026, 11)).first { it.ref.startsWith("sick:") }
        shot("SickPay") { App(sickModel, UiState(sheet = SheetReq("flow", flow = sickFlow))) }
        val shortJob = calJob.copy(startedAt = Date(2025, 7, 1), seniorityMonths = null)
        val shortModel = model(demo.copy(demo = false, jobs = listOf(shortJob)))
        val shortFlow = shortModel.engine.incomes(YearMonth(2026, 11)).first { it.ref.startsWith("sick:") }
        shotTall("SickPayShort") { App(shortModel, UiState(sheet = SheetReq("flow", flow = shortFlow))) }
        // Кредитка с льготным периодом (задача №1).
        val cardTerms = CardTerms("c1", GraceMode.MONTHS, 4, 5, 2790, 500, rub(2_600), 25)
        fun cardProfile(t: CardTerms, debt: Kop, ops: List<Op> = emptyList()): Profile {
            val base = demo.copy(demo = false)
            val p = base.copy(accounts = base.accounts.map { if (it.kind == Account.Kind.CARD) it.copy(balance = -debt) else it })
            return AccountEdits.setCardTerms(p, "Кредитка", t).let { it.copy(ops = it.ops + ops) }
        }
        val graceCard = cardProfile(cardTerms, 0, listOf(Op("k1", Demo.today, -rub(4_200), "Кредитка", "Продукты", "Продукты"),
            Op("k2", Demo.today, -rub(8_200), "Кредитка", "Техника", "Телевизор")))
        val debtCard = cardProfile(cardTerms.copy(linesAt = Demo.today, lines = listOf(BankLine(false, rub(18_400), Date(2026, 11, 25)),
            BankLine(true, rub(2_600), Date(2026, 11, 25)))), rub(118_400))
        shot("CardGrace") { App(model(graceCard), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка"))) }
        shot("CardNoGrace") { App(model(debtCard), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка"))) }
        shotTall("CardNoGraceFull") { App(model(debtCard), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка"))) }
        shot("CardLines") { App(model(debtCard), UiState(tab = 2, sheet = SheetReq("card", account = "Кредитка", id = "1"))) }
        shot("CardTerms") { App(model(debtCard), UiState(tab = 2, sheet = SheetReq("cardterms", account = "Кредитка"))) }
        shot("CardTermsNew") { App(model(demo.copy(demo = false)), UiState(tab = 2, sheet = SheetReq("cardterms", account = "Кредитка"))) }
        shot("GoalsCard") { App(model(debtCard), UiState(tab = 2)) }
        shot("MainCardPay") { App(model(debtCard), UiState(part = 2)) }
        shot("RadarCard") { App(model(debtCard.copy(backupAt = Demo.today)), UiState(sheet = SheetReq("radar"))) }
        // Сверка 27 ноября: долг карты больше расчётного, в плане было погашение 18 400 от 25 ноября.
        val askDay = Date(2026, 11, 27)
        val calcDebt = -Engine(debtCard).balances(askDay).first { it.name == "Кредитка" }.balance
        val asked = debtCard.copy(ops = debtCard.ops + Op("rec", askDay, -(rub(119_300) - calcDebt), "Кредитка", CardLedger.UNRECORDED, CardLedger.RECONCILE_NOTE))
        shot("CardQuestion") { App(AppModel(null, { askDay }, asked), UiState(sheet = SheetReq("cardq"))) }
    }
}
