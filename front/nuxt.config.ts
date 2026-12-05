// https://nuxt.com/docs/api/configuration/nuxt-config
export default defineNuxtConfig({
  compatibilityDate: '2026-12-01',
  ssr: true,
  devtools: { enabled: true },

  modules: ['@nuxt/eslint', '@nuxtjs/i18n'],

  css: ['~/assets/scss/main.scss'],

  runtimeConfig: {
    // URL interne de l'API Spring, jamais exposée au navigateur.
    // Surchargée en production par NUXT_API_BASE (ex. http://tl-api:8080).
    apiBase: 'http://localhost:8080',
    // Site caché jusqu'au feu vert : mot de passe global et noindex.
    // NUXT_SITE_LOCKED=false ouvre le site au public.
    siteLocked: true,
    sitePassword: '',
  },

  i18n: {
    defaultLocale: 'fr',
    strategy: 'no_prefix',
    locales: [{ code: 'fr', language: 'fr-FR', file: 'fr.json' }],
  },

  app: {
    head: {
      htmlAttrs: { lang: 'fr' },
      title: 'Terre Lointaine',
      meta: [{ name: 'viewport', content: 'width=device-width, initial-scale=1' }],
    },
  },

  routeRules: {
    // L'administration et les aperçus ne doivent jamais être indexés.
    '/admin/**': { headers: { 'X-Robots-Tag': 'noindex, nofollow' } },
  },

  nitro: {
    routeRules: {
      '/**': {
        headers: {
          'X-Content-Type-Options': 'nosniff',
          'Referrer-Policy': 'strict-origin-when-cross-origin',
          'X-Frame-Options': 'DENY',
        },
      },
    },
  },

  $development: {
    runtimeConfig: {
      siteLocked: false,
    },
  },

  typescript: {
    strict: true,
  },
})
