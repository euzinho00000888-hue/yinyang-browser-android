package com.yinyang.browser.web

import android.text.Html

/** Páginas internas em preto e branco, com o símbolo yin-yang. */
object ErrorPages {
    private const val SYMBOL = """<svg viewBox="0 0 100 100" width="84" height="84"><circle cx="50" cy="50" r="48" fill="#fff" stroke="#888" stroke-width="2"/>
<path d="M50,2A48,48 0 0 1 50,98A24,24 0 0 1 50,50A24,24 0 0 0 50,2Z" fill="#000"/><circle cx="50" cy="26" r="7" fill="#000"/><circle cx="50" cy="74" r="7" fill="#fff"/></svg>"""

    private fun esc(s: String) = Html.escapeHtml(s)

    private fun page(title: String, message: String, buttons: String): String = """
<!doctype html><html lang="pt-BR"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(title)}</title><style>
:root{color-scheme:light dark}
body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;font-family:system-ui,sans-serif;background:#fff;color:#0a0a0a}
@media(prefers-color-scheme:dark){body{background:#000;color:#f5f5f5}.btn{background:#fff;color:#000}.btn.alt{background:transparent;color:#fff;border-color:#555}}
.box{max-width:420px;padding:32px;text-align:center}h1{font-size:22px;margin:18px 0 8px}p{opacity:.75;line-height:1.5;word-break:break-word}
.btn{display:inline-block;margin:8px 4px 0;padding:12px 22px;border-radius:24px;background:#000;color:#fff;text-decoration:none;font-weight:600;border:1px solid transparent}
.btn.alt{background:transparent;color:#000;border-color:#bbb}svg{animation:spin 12s linear infinite}@keyframes spin{to{transform:rotate(360deg)}}
</style></head><body><div class="box">$SYMBOL<h1>${esc(title)}</h1><p>$message</p>$buttons</div></body></html>"""

    fun network(url: String, description: String): String = page(
        "Não foi possível abrir a página",
        "${esc(description)}<br><small>${esc(url)}</small>",
        """<a class="btn" href="${esc(url)}">Tentar de novo</a><a class="btn alt" href="yinyang://home">Início</a>"""
    )

    fun httpFallback(httpUrl: String, host: String): String = page(
        "Este site não oferece conexão segura",
        "O Yin&amp;Yang tentou abrir <b>${esc(host)}</b> com HTTPS e não conseguiu. Continuar em HTTP significa que outras pessoas na rede podem ver e alterar o que você envia e recebe.",
        """<a class="btn alt" href="yinyang://home">Voltar ao início</a><a class="btn" href="yinyang://allow-http?u=${java.net.URLEncoder.encode(httpUrl, "UTF-8")}">Continuar em HTTP</a>"""
    )

    fun ssl(url: String, host: String, reason: String): String = page(
        "Sua conexão não é segura",
        "O certificado de <b>${esc(host)}</b> não é confiável (${esc(reason)}). Atacantes podem estar tentando roubar seus dados.",
        """<a class="btn" href="yinyang://home">Voltar ao início</a><a class="btn alt" href="yinyang://proceed-ssl?u=${java.net.URLEncoder.encode(url, "UTF-8")}">Continuar mesmo assim (inseguro)</a>"""
    )
}
