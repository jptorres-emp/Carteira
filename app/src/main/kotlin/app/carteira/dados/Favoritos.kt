package app.carteira.dados

/**
 * Junta as estrelas da folha (coluna «Seguir» da Watchlist, ponte v11) aos favoritos do telemóvel. Só conta o que
 * mudou na folha desde a última vez: uma estrela nova entra, uma que saiu da folha sai, e o que tirares ou juntares
 * no telemóvel fica como o deixaste.
 */
object Favoritos {
    /** As estrelas da folha, ou null se ela (ou a ponte) não tiver a coluna. */
    fun daFolha(watchlist: List<ItemWatchlist>): Set<String>? =
        if (watchlist.none { it.seguir != null }) null else watchlist.filter { it.seguir == true }.map { it.ticker }.toSet()

    fun juntar(atuais: Set<String>, folhaAntes: Set<String>, folhaAgora: Set<String>): Set<String> =
        atuais - (folhaAntes - folhaAgora) + (folhaAgora - folhaAntes)
}
