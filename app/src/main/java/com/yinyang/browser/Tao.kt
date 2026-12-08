package com.yinyang.browser

/** Pequenas frases de sabedoria taoísta para a página inicial e lembretes de pausa. */
object Tao {
    private val quotes = listOf(
        "A jornada de mil milhas começa com um único passo.",
        "Quem conhece os outros é sábio; quem conhece a si mesmo é iluminado.",
        "A água vence a rocha não pela força, mas pela constância.",
        "Onde há luz, há sombra. Um não existe sem o outro.",
        "Faça menos, e nada ficará por fazer.",
        "A suavidade vence a dureza.",
        "Quem se contenta com o que tem é rico.",
        "O silêncio também é uma resposta.",
        "Esvazie a xícara para que ela possa ser preenchida.",
        "Nada é mais flexível que a água, e nada a supera.",
        "No equilíbrio entre o ver e o não ver, mora a calma.",
        "Não force o rio: ele já sabe o caminho do mar.",
        "O sábio não acumula; quanto mais dá, mais tem.",
        "A pressa é o oposto do caminho.",
        "Conhecer o suficiente é a maior riqueza.",
        "Respire. A página pode esperar."
    )

    fun random(): String = quotes.random()
    fun breakReminder(): String = "Pausa Zen: respire fundo, alongue-se e devolva o foco. ☯"
}
