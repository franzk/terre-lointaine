/**
 * Relais /api/** → API Spring.
 * Seul le front est joignable depuis ka-proxy : l'API reste sur le réseau interne du projet.
 * Les en-têtes sensibles ou falsifiables sont retirés (voir relayHeaders).
 */
export default defineEventHandler((event) => {
  const { apiBase } = useRuntimeConfig(event)
  const target = relayTarget(apiBase, event.path)
  if (!target) throw createError({ statusCode: 404 })

  const hasBody = event.method !== 'GET' && event.method !== 'HEAD'
  return sendProxy(event, target, {
    fetchOptions: {
      method: event.method,
      headers: relayHeaders(getProxyRequestHeaders(event)),
      // Corps transmis en flux : les envois d'images ne sont pas chargés en mémoire.
      body: hasBody ? getRequestWebStream(event) : undefined,
      duplex: hasBody ? 'half' : undefined,
    },
  })
})
