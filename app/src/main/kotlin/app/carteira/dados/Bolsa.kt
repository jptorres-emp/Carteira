package app.carteira.dados

import java.time.DayOfWeek
import java.time.LocalDate

/** Os dias em que nenhuma das bolsas da carteira abre: fins de semana, Ano Novo e Natal. */
object Bolsa {
    fun fechada(dia: LocalDate): Boolean =
        dia.dayOfWeek == DayOfWeek.SATURDAY || dia.dayOfWeek == DayOfWeek.SUNDAY ||
            (dia.monthValue == 1 && dia.dayOfMonth == 1) || (dia.monthValue == 12 && dia.dayOfMonth == 25)

    /** "hoje", ou "na última sessão" quando a bolsa está fechada o dia todo (a variação da folha é a de antes). */
    fun quando(diaIso: String): String =
        if (runCatching { fechada(LocalDate.parse(diaIso.take(10))) }.getOrDefault(false)) "na última sessão" else "hoje"
}
