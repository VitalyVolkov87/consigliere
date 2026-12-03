package com.wolfpaw.consigliere3.core.engine

import com.wolfpaw.consigliere3.core.Date
import com.wolfpaw.consigliere3.core.model.ClosedPart
import com.wolfpaw.consigliere3.core.model.Profile

/**
 * Снимки закрытых частей, которые надо дописать в профиль (закрытый период, HISTORY раздел 2).
 *
 * Правило: часть закрыта, если её последний день строго раньше [today]. Часть, которая заканчивается сегодня,
 * снимка не получает: она закрывается после своего последнего дня, то есть при первом запуске со следующего дня.
 * Остаток периода (`MoneyView.left`) это другая величина: лимит минус записанные траты, и он может
 * быть отрицательным, когда период ушёл в перерасход. Закрытие про лимит, и здесь граница именно [today].
 *
 * Лимит [ClosedPart.allotted] берётся из [MonthBudget.parts], а не считается здесь заново: части месяца уже
 * знают про записанные снимки (`Engine.parts` подставляет лимит из снимка по дате начала), поэтому дописанные
 * ранее снимки не теряются, а смещение денег между частями месяца считается один раз и в одном месте.
 *
 * Функция чистая: [profile] и [months] только читаются, ничего не мутируется, время снаружи ([today]),
 * поэтому результат воспроизводим. Она же идемпотентная: если записать возвращённые снимки в профиль и вызвать
 * функцию снова, вернётся пустой список - снимок с тем же [ClosedPart.start] уже есть и второй раз не пишется
 * (HISTORY раздел 6, пункт 3: повторный запуск не создаёт второй снимок той же части).
 *
 * [ClosedPart.closedAt] - день, когда снимок записан, то есть [today]: по нему видно, когда лимит заморозился.
 *
 * @return снимки по возрастанию даты начала части; пустой список - дописывать нечего.
 */
fun pendingClosedParts(profile: Profile, months: List<MonthBudget>, today: Date): List<ClosedPart> {
    val known = profile.closedParts.mapTo(HashSet(profile.closedParts.size)) { it.start }
    return months
        .asSequence()
        .flatMap { it.parts.asSequence() }
        .filter { it.end < today && it.start !in known }
        .sortedBy { it.start }
        .distinctBy { it.start }
        .map { part -> ClosedPart(start = part.start, end = part.end, allotted = part.allotted, closedAt = today) }
        .toList()
}
