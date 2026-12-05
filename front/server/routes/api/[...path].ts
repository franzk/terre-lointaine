import { joinURL } from 'ufo'

/**
 * Relais /api/** → API Spring.
 * Seul le front est joignable depuis ka-proxy : l'API reste sur le réseau interne du projet.
 */
export default defineEventHandler((event) => {
  const { apiBase } = useRuntimeConfig(event)
  const target = joinURL(apiBase, event.path)
  return proxyRequest(event, target)
})
