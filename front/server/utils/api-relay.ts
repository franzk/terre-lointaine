/**
 * En-têtes que le relais /api ne transmet jamais à l'API Spring :
 * - authorization porte le mot de passe global du site (verrouillage), qui ne regarde pas l'API ;
 * - les en-têtes Forwarded/X-Forwarded-Host/Port/Prefix viennent du navigateur et ne sont pas fiables.
 *   Spring les lit (forward-headers-strategy) pour construire ses URL : un visiteur pourrait
 *   lui faire croire qu'il est servi sous un autre domaine.
 * - X-Forwarded-For : ka-proxy ne le pose pas, il viendrait donc tel quel du navigateur et Spring
 *   en ferait l'adresse du visiteur. L'adresse fiable est X-Real-IP, écrasée par ka-proxy.
 */
const DROPPED_HEADERS = new Set([
  'authorization',
  'forwarded',
  'x-forwarded-for',
  'x-forwarded-host',
  'x-forwarded-port',
  'x-forwarded-prefix',
  'x-forwarded-server',
])

export function relayHeaders(headers: Record<string, string>): Record<string, string> {
  return Object.fromEntries(
    Object.entries(headers).filter(([name]) => !DROPPED_HEADERS.has(name.toLowerCase())),
  )
}

/**
 * URL cible du relais, ou null si le chemin sort de /api/ une fois normalisé.
 * fetch résout « .. » et « %2e%2e » : sans ce contrôle, /api/../actuator/… atteindrait
 * n'importe quelle route de Spring.
 */
export function relayTarget(apiBase: string, path: string): string | null {
  const url = new URL(path, apiBase)
  return url.pathname.startsWith('/api/') ? url.href : null
}
