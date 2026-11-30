#!/usr/bin/env python3
"""Vigila los endpoints no oficiales de los que la app lee los límites.

Para cada proveedor hace dos comprobaciones:

1. Sin credenciales (siempre): un endpoint vivo responde 401/403/429. Un 404/410
   significa que lo han quitado o movido.
2. Con credenciales (opcional, si existe el secreto `<PROVIDER>_TOKEN`): debe
   responder 200 con las claves JSON que usan los parsers de la app.

Escribe un informe JSON (--report) que el workflow usa para abrir o cerrar
issues. Sale con código 0 salvo error del propio script.
Solo usa la biblioteca estándar para ejecutarse en cualquier runner.
"""
from __future__ import annotations

import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request

USER_AGENT = "PersonalLimits-endpoint-monitor/1.0 (+https://github.com/ericmargay/Personal_Limits)"

# Deben coincidir con las URL, cabeceras y claves de Shared/Providers/*.swift.
PROVIDERS = {
    "claude": {
        "name": "Claude",
        "url": "https://api.anthropic.com/api/oauth/usage",
        "headers": lambda t: {"Authorization": f"Bearer {t}", "anthropic-beta": "oauth-2025-04-20"},
        # ClaudeUsageParser: basta con una de las ventanas conocidas.
        "any_keys": ["five_hour", "seven_day"],
        "source": "Shared/Providers/ClaudeProvider.swift",
    },
    "codex": {
        "name": "Codex",
        "url": "https://chatgpt.com/backend-api/wham/usage",
        "headers": lambda t: {"Authorization": f"Bearer {t}",
                              **({"ChatGPT-Account-Id": os.environ["CODEX_ACCOUNT_ID"]}
                                 if os.environ.get("CODEX_ACCOUNT_ID") else {})},
        "any_keys": ["rate_limit"],
        "source": "Shared/Providers/CodexProvider.swift",
    },
    "cursor": {
        "name": "Cursor",
        "url": "https://cursor.com/api/usage-summary",
        "headers": lambda t: {"Authorization": f"Bearer {t}", "Origin": "https://cursor.com",
                              "Cookie": "WorkosCursorSessionToken=" + (
                                  f"{os.environ['CURSOR_USER_ID']}%3A%3A{t}" if os.environ.get("CURSOR_USER_ID") else t)},
        "any_keys": ["individualUsage", "planUsagePercent", "usagePercent"],
        "source": "Shared/Providers/CursorProvider.swift",
    },
    "copilot": {
        "name": "Copilot",
        "url": "https://api.github.com/copilot_internal/user",
        "headers": lambda t: {"Authorization": f"token {t}", "Accept": "application/json",
                              "Editor-Version": "vscode/1.99.0", "Editor-Plugin-Version": "copilot-chat/0.26.0",
                              "X-GitHub-Api-Version": "2025-04-01"},
        "any_keys": ["quota_snapshots", "monthly_quotas"],
        "source": "Shared/Providers/CopilotProvider.swift",
    },
    "grok": {
        "name": "Grok",
        "url": "https://cli-chat-proxy.grok.com/v1/billing?format=credits",
        "headers": lambda t: {"Authorization": f"Bearer {t}", "x-xai-token-auth": "xai-grok-cli"},
        "any_keys": ["onDemandUsed", "onDemandCap", "config"],
        "source": "Shared/Providers/GrokProvider.swift",
    },
}

ALIVE_WITHOUT_AUTH = {401, 403, 429}
GONE = {404, 405, 410}


def fetch(url: str, headers: dict[str, str], attempts: int = 3) -> tuple[int | None, bytes, str]:
    """Devuelve (status, cuerpo, error). Reintenta errores de red y 5xx."""
    last_error = ""
    for attempt in range(attempts):
        request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT, **headers})
        try:
            with urllib.request.urlopen(request, timeout=20) as response:
                return response.status, response.read(65536), ""
        except urllib.error.HTTPError as error:
            body = error.read(65536)
            if error.code < 500:
                return error.code, body, ""
            last_error = f"HTTP {error.code}"
            status: int | None = error.code
        except Exception as error:  # noqa: BLE001 — DNS, TLS, timeout…
            last_error = f"{type(error).__name__}: {error}"
            status = None
        if attempt < attempts - 1:
            time.sleep(5 * (attempt + 1))
    return status, b"", last_error


def check(provider_id: str, spec: dict) -> dict:
    result = {"provider": provider_id, "name": spec["name"], "url": spec["url"], "source": spec["source"],
              "state": "ok", "details": []}

    def fail(state: str, message: str) -> None:
        # broken > token > flaky > ok
        order = ["ok", "flaky", "token", "broken"]
        if order.index(state) > order.index(result["state"]):
            result["state"] = state
        result["details"].append(message)

    status, body, error = fetch(spec["url"], {})
    if status in ALIVE_WITHOUT_AUTH:
        result["details"].append(f"Sin credenciales: HTTP {status} (endpoint vivo).")
    elif status in GONE:
        fail("broken", f"Sin credenciales: HTTP {status}. El endpoint parece eliminado o movido.")
    elif status is None or status >= 500:
        fail("flaky", f"Sin credenciales: {error or 'sin respuesta'} tras 3 intentos.")
    else:
        fail("broken", f"Sin credenciales: HTTP {status} inesperado (se esperaba 401/403/429). "
                       f"Cuerpo: {body[:200]!r}")

    token = os.environ.get(f"{provider_id.upper()}_TOKEN", "").strip()
    if not token:
        result["details"].append("Sin secreto de token: no se comprueba el formato de la respuesta.")
        return result

    status, body, error = fetch(spec["url"], spec["headers"](token))
    if status == 200:
        try:
            payload = json.loads(body)
        except ValueError:
            fail("broken", "Con token: HTTP 200 pero la respuesta no es JSON.")
            return result
        if not isinstance(payload, dict) or not any(key in payload for key in spec["any_keys"]):
            keys = sorted(payload.keys())[:25] if isinstance(payload, dict) else type(payload).__name__
            fail("broken", f"Con token: faltan todas las claves esperadas {spec['any_keys']}. "
                           f"Claves recibidas: {keys}")
        else:
            result["details"].append("Con token: HTTP 200 y formato reconocido.")
    elif status in (401, 403):
        fail("token", f"Con token: HTTP {status}. El token del monitor caducó o fue revocado; "
                      f"renueva el secreto {provider_id.upper()}_TOKEN.")
    elif status in GONE:
        fail("broken", f"Con token: HTTP {status}. El endpoint parece eliminado o movido.")
    elif status == 429:
        result["details"].append("Con token: HTTP 429 (limitado); se reintentará en la próxima ejecución.")
    elif status is None or status >= 500:
        fail("flaky", f"Con token: {error or 'sin respuesta'} tras 3 intentos.")
    else:
        fail("broken", f"Con token: HTTP {status} inesperado. Cuerpo: {body[:200]!r}")
    return result


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--report", default="endpoint-report.json")
    parser.add_argument("--only", nargs="*", choices=sorted(PROVIDERS))
    args = parser.parse_args()

    results = [check(pid, spec) for pid, spec in PROVIDERS.items() if not args.only or pid in args.only]
    with open(args.report, "w", encoding="utf-8") as handle:
        json.dump(results, handle, ensure_ascii=False, indent=2)

    icons = {"ok": "✅", "flaky": "⚠️", "token": "🔑", "broken": "❌"}
    lines = ["| Proveedor | Estado | Detalle |", "|---|---|---|"]
    for r in results:
        lines.append(f"| {r['name']} | {icons[r['state']]} {r['state']} | {'<br>'.join(r['details'])} |")
    summary = "\n".join(lines)
    print(summary)
    if path := os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(path, "a", encoding="utf-8") as handle:
            handle.write("## Endpoints de límites\n\n" + summary + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
