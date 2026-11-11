package com.wolfpaw.consigliere.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Screen IDs from the selected Claude PDF atlas. Review revision 01. */
enum class CatalogScreen(val id:String,val title:String,val width:Int=390,val height:Int=844) {
    Screen1_01("1.01","Обещание приложения",390,844),
    Screen1_02("1.02","Расчёт зарплаты",390,844),
    Screen1_03("1.03","Ровная жизнь при неровных доходах",390,844),
    Screen1_04("1.04","Досрочное погашение",390,844),
    Screen1_05("1.05","Дорожная карта целей",390,844),
    Screen1_06("1.06","Меньше ручного ввода",390,844),
    Screen1_07("1.07","Учебный месяц",390,844),
    Screen1_08("1.08","Первая учебная подсказка",390,844),
    Screen1_09("1.09","Вторая учебная подсказка",390,844),
    Screen1_10("1.10","Выбор источников дохода",390,844),
    Screen1_11("1.11","График первой работы",390,844),
    Screen1_12("1.12","Оклад и надбавки",390,844),
    Screen1_13("1.13","Премии",390,844),
    Screen1_14("1.14","Дни выплат",390,844),
    Screen1_15("1.15","Предварительный листок",390,844),
    Screen1_16("1.16","Разбор отличия",390,844),
    Screen1_17("1.17","Удержание из листка",390,844),
    Screen1_18("1.18","Подработка самозанятого",390,844),
    Screen1_19("1.19","Обязательные платежи",390,844),
    Screen1_20("1.20","Кредиты и карта",390,844),
    Screen1_21("1.21","Начальные остатки",390,844),
    Screen1_22("1.22","Итог мастера",390,844),
    Screen2_01("2.01","Месяц целиком",390,844),
    Screen2_02("2.02","Период до аванса",390,844),
    Screen2_03("2.03","Развёрнутая лента",390,844),
    Screen2_04("2.04","Расходы после новых покупок",390,844),
    Screen2_05("2.05","Последствия кредитной покупки",390,844),
    Screen2_06("2.06","Все счета",390,844),
    Screen2_07("2.07","Расшифровка месяца",390,844),
    Screen2_08("2.08","Расшифровка периода",390,844),
    Screen2_09("2.09","Быстрая запись еды",390,844),
    Screen2_10("2.10","Полная форма траты",390,844),
    Screen2_11("2.11","Календарь траты",390,844),
    Screen2_12("2.12","Трата рядом со сверкой",390,844),
    Screen2_13("2.13","Доход с повтором",390,844),
    Screen2_14("2.14","Диапазон дохода",390,844),
    Screen2_15("2.15","Выбор источника",390,844),
    Screen2_16("2.16","Поступление, похожее на аванс",390,844),
    Screen2_17("2.17","Перевод, похожий на погашение",390,844),
    Screen2_18("2.18","Большой перевод во вклад или кредит",390,844),
    Screen2_19("2.19","Редактирование повтора",390,844),
    Screen2_20("2.20","Подтверждение удаления",390,844),
    Screen2_21("2.21","Листок обычной зарплаты",390,844),
    Screen2_22("2.22","Листок и переход к условиям",390,844),
    Screen2_23("2.23","Ввод остатков для сверки",390,844),
    Screen2_24("2.24","Совпавшие остатки",390,844),
    Screen2_25("2.25","Поиск причин расхождения",390,844),
    Screen2_26("2.26","Уточнение расходов после сверки",390,844),
    Screen2_27("2.27","Итог сверки",390,844),
    Screen3_01("3.01","Лесенка жизни",390,844),
    Screen3_02("3.02","Выбор строки месяца",390,844),
    Screen3_03("3.03","Разбор ноябрьского месяца",390,844),
    Screen3_04("3.04","Набор «Все»",390,844),
    Screen3_05("3.05","Альбомная таблица",844,390),
    Screen3_06("3.06","Выбор наборов",390,844),
    Screen3_07("3.07","График кредитов",390,844),
    Screen3_08("3.08","График накоплений",390,844),
    Screen3_09("3.09","График капитала",390,844),
    Screen3_10("3.10","График доходов",390,844),
    Screen3_11("3.11","План по годам",390,844),
    Screen3_12("3.12","Дорога целей",390,844),
    Screen3_13("3.13","Раскрытая дорога",390,844),
    Screen3_14("3.14","Сравнение погашений",390,844),
    Screen3_15("3.15","Настройка досрочки",390,844),
    Screen3_16("3.16","Свой порядок долгов",390,844),
    Screen3_17("3.17","Кредитная карта",390,844),
    Screen3_18("3.18","Потребительский кредит",390,844),
    Screen3_19("3.19","Изменение условий кредита",390,844),
    Screen3_20("3.20","Рефинансирование",390,844),
    Screen3_21("3.21","Цель «Отпуск»",390,844),
    Screen3_22("3.22","Создание своей цели",390,844),
    Screen3_23("3.23","Подушка",390,844),
    Screen3_24("3.24","Каталог инструментов",390,844),
    Screen3_25("3.25","Новый инструмент",390,844),
    Screen3_26("3.26","Сравнение инвестиционных сценариев",390,844),
    Screen3_27("3.27","Сбалансированный сценарий",390,844),
    Screen4_01("4.01","Главная «Моих данных»",390,844),
    Screen4_02("4.02","Доходы раскрыты",390,844),
    Screen4_03("4.03","Добавление дохода",390,844),
    Screen4_04("4.04","Параметры работы",390,844),
    Screen4_05("4.05","Негарантированная премия",390,844),
    Screen4_06("4.06","История условий",390,844),
    Screen4_07("4.07","Дни выплат и отпуск",390,844),
    Screen4_08("4.08","Сетка даты выплаты",390,844),
    Screen4_09("4.09","Личный календарь",390,844),
    Screen4_10("4.10","Отметка рабочего дня",390,844),
    Screen4_11("4.11","Правка производственного дня",390,844),
    Screen4_12("4.12","Региональные праздники",390,844),
    Screen4_13("4.13","Расчёт отпускных",390,844),
    Screen4_14("4.14","История выплат",390,844),
    Screen4_15("4.15","Самозанятость",390,844),
    Screen4_16("4.16","Пенсия",390,844),
    Screen4_17("4.17","Виды удержаний",390,844),
    Screen4_18("4.18","Алименты",390,844),
    Screen4_19("4.19","Список счетов",390,844),
    Screen4_20("4.20","Тип нового счёта",390,844),
    Screen4_21("4.21","Категории",390,844),
    Screen4_22("4.22","Настройки",390,844),
}

@Composable
fun Screen1_01(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.01",modifier,values,onEvent)
}

@Composable
fun Screen1_02(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.02",modifier,values,onEvent)
}

@Composable
fun Screen1_03(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.03",modifier,values,onEvent)
}

@Composable
fun Screen1_04(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.04",modifier,values,onEvent)
}

@Composable
fun Screen1_05(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.05",modifier,values,onEvent)
}

@Composable
fun Screen1_06(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.06",modifier,values,onEvent)
}

@Composable
fun Screen1_07(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.07",modifier,values,onEvent)
}

@Composable
fun Screen1_08(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.08",modifier,values,onEvent)
}

@Composable
fun Screen1_09(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.09",modifier,values,onEvent)
}

@Composable
fun Screen1_10(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.10",modifier,values,onEvent)
}

@Composable
fun Screen1_11(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.11",modifier,values,onEvent)
}

@Composable
fun Screen1_12(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.12",modifier,values,onEvent)
}

@Composable
fun Screen1_13(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.13",modifier,values,onEvent)
}

@Composable
fun Screen1_14(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.14",modifier,values,onEvent)
}

@Composable
fun Screen1_15(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.15",modifier,values,onEvent)
}

@Composable
fun Screen1_16(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.16",modifier,values,onEvent)
}

@Composable
fun Screen1_17(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.17",modifier,values,onEvent)
}

@Composable
fun Screen1_18(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.18",modifier,values,onEvent)
}

@Composable
fun Screen1_19(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.19",modifier,values,onEvent)
}

@Composable
fun Screen1_20(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.20",modifier,values,onEvent)
}

@Composable
fun Screen1_21(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.21",modifier,values,onEvent)
}

@Composable
fun Screen1_22(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("1.22",modifier,values,onEvent)
}

@Composable
fun Screen2_01(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.01",modifier,values,onEvent)
}

@Composable
fun Screen2_02(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.02",modifier,values,onEvent)
}

@Composable
fun Screen2_03(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.03",modifier,values,onEvent)
}

@Composable
fun Screen2_04(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.04",modifier,values,onEvent)
}

@Composable
fun Screen2_05(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.05",modifier,values,onEvent)
}

@Composable
fun Screen2_06(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.06",modifier,values,onEvent)
}

@Composable
fun Screen2_07(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.07",modifier,values,onEvent)
}

@Composable
fun Screen2_08(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.08",modifier,values,onEvent)
}

@Composable
fun Screen2_09(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.09",modifier,values,onEvent)
}

@Composable
fun Screen2_10(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.10",modifier,values,onEvent)
}

@Composable
fun Screen2_11(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.11",modifier,values,onEvent)
}

@Composable
fun Screen2_12(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.12",modifier,values,onEvent)
}

@Composable
fun Screen2_13(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.13",modifier,values,onEvent)
}

@Composable
fun Screen2_14(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.14",modifier,values,onEvent)
}

@Composable
fun Screen2_15(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.15",modifier,values,onEvent)
}

@Composable
fun Screen2_16(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.16",modifier,values,onEvent)
}

@Composable
fun Screen2_17(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.17",modifier,values,onEvent)
}

@Composable
fun Screen2_18(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.18",modifier,values,onEvent)
}

@Composable
fun Screen2_19(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.19",modifier,values,onEvent)
}

@Composable
fun Screen2_20(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.20",modifier,values,onEvent)
}

@Composable
fun Screen2_21(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.21",modifier,values,onEvent)
}

@Composable
fun Screen2_22(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.22",modifier,values,onEvent)
}

@Composable
fun Screen2_23(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.23",modifier,values,onEvent)
}

@Composable
fun Screen2_24(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.24",modifier,values,onEvent)
}

@Composable
fun Screen2_25(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.25",modifier,values,onEvent)
}

@Composable
fun Screen2_26(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.26",modifier,values,onEvent)
}

@Composable
fun Screen2_27(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("2.27",modifier,values,onEvent)
}

@Composable
fun Screen3_01(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.01",modifier,values,onEvent)
}

@Composable
fun Screen3_02(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.02",modifier,values,onEvent)
}

@Composable
fun Screen3_03(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.03",modifier,values,onEvent)
}

@Composable
fun Screen3_04(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.04",modifier,values,onEvent)
}

@Composable
fun Screen3_05(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.05",modifier,values,onEvent)
}

@Composable
fun Screen3_06(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.06",modifier,values,onEvent)
}

@Composable
fun Screen3_07(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.07",modifier,values,onEvent)
}

@Composable
fun Screen3_08(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.08",modifier,values,onEvent)
}

@Composable
fun Screen3_09(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.09",modifier,values,onEvent)
}

@Composable
fun Screen3_10(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.10",modifier,values,onEvent)
}

@Composable
fun Screen3_11(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.11",modifier,values,onEvent)
}

@Composable
fun Screen3_12(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.12",modifier,values,onEvent)
}

@Composable
fun Screen3_13(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.13",modifier,values,onEvent)
}

@Composable
fun Screen3_14(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.14",modifier,values,onEvent)
}

@Composable
fun Screen3_15(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.15",modifier,values,onEvent)
}

@Composable
fun Screen3_16(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.16",modifier,values,onEvent)
}

@Composable
fun Screen3_17(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.17",modifier,values,onEvent)
}

@Composable
fun Screen3_18(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.18",modifier,values,onEvent)
}

@Composable
fun Screen3_19(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.19",modifier,values,onEvent)
}

@Composable
fun Screen3_20(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.20",modifier,values,onEvent)
}

@Composable
fun Screen3_21(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.21",modifier,values,onEvent)
}

@Composable
fun Screen3_22(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.22",modifier,values,onEvent)
}

@Composable
fun Screen3_23(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.23",modifier,values,onEvent)
}

@Composable
fun Screen3_24(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.24",modifier,values,onEvent)
}

@Composable
fun Screen3_25(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.25",modifier,values,onEvent)
}

@Composable
fun Screen3_26(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.26",modifier,values,onEvent)
}

@Composable
fun Screen3_27(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("3.27",modifier,values,onEvent)
}

@Composable
fun Screen4_01(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.01",modifier,values,onEvent)
}

@Composable
fun Screen4_02(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.02",modifier,values,onEvent)
}

@Composable
fun Screen4_03(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.03",modifier,values,onEvent)
}

@Composable
fun Screen4_04(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.04",modifier,values,onEvent)
}

@Composable
fun Screen4_05(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.05",modifier,values,onEvent)
}

@Composable
fun Screen4_06(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.06",modifier,values,onEvent)
}

@Composable
fun Screen4_07(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.07",modifier,values,onEvent)
}

@Composable
fun Screen4_08(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.08",modifier,values,onEvent)
}

@Composable
fun Screen4_09(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.09",modifier,values,onEvent)
}

@Composable
fun Screen4_10(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.10",modifier,values,onEvent)
}

@Composable
fun Screen4_11(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.11",modifier,values,onEvent)
}

@Composable
fun Screen4_12(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.12",modifier,values,onEvent)
}

@Composable
fun Screen4_13(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.13",modifier,values,onEvent)
}

@Composable
fun Screen4_14(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.14",modifier,values,onEvent)
}

@Composable
fun Screen4_15(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.15",modifier,values,onEvent)
}

@Composable
fun Screen4_16(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.16",modifier,values,onEvent)
}

@Composable
fun Screen4_17(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.17",modifier,values,onEvent)
}

@Composable
fun Screen4_18(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.18",modifier,values,onEvent)
}

@Composable
fun Screen4_19(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.19",modifier,values,onEvent)
}

@Composable
fun Screen4_20(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.20",modifier,values,onEvent)
}

@Composable
fun Screen4_21(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.21",modifier,values,onEvent)
}

@Composable
fun Screen4_22(modifier:Modifier=Modifier,values:Map<String,String> = emptyMap(),onEvent:(ScreenEvent)->Unit = {}) {
    ConsigliereScreen("4.22",modifier,values,onEvent)
}

