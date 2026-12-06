// https://nuxt.com/docs/api/configuration/nuxt-config
export default defineNuxtConfig({
  compatibilityDate: '2026-12-01',
  ssr: true,
  devtools: { enabled: true },

  modules: ['@nuxt/eslint', '@nuxtjs/i18n', 'nuxt-security'],

  css: ['~/assets/scss/main.scss'],

  runtimeConfig: {
    // URL interne de l'API Spring, jamais exposée au navigateur.
    // Surchargée en production par NUXT_API_BASE (ex. http://tl-api:8080).
    apiBase: 'http://localhost:8080',
    // Site caché jusqu'au feu vert : mot de passe global et noindex.
    // NUXT_SITE_LOCKED=false ouvre le site au public.
    siteLocked: true,
    sitePassword: '',
    public: {
      // Univers affiché par le site public (V1 : un seul). NUXT_PUBLIC_UNIVERSE_ID pour le changer.
      universeId: 'terre-lointaine',
    },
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
    // Lots d'import JSON : 5 Mo côté API, un peu de marge ici.
    '/api/admin/universes/*/import/**': {
      security: { requestSizeLimiter: { maxRequestSizeInBytes: 6_000_000 } },
    },
    '/api/admin/universes/*/import': {
      security: { requestSizeLimiter: { maxRequestSizeInBytes: 6_000_000 } },
    },
  },

  // En-têtes de sécurité (nuxt-security) : CSP stricte à nonce, HSTS, isolation d'origine.
  security: {
    nonce: true,
    headers: {
      contentSecurityPolicy: {
        'default-src': ["'self'"],
        'base-uri': ["'none'"],
        'object-src': ["'none'"],
        'frame-ancestors': ["'none'"],
        'form-action': ["'self'"],
        'script-src': ["'self'", "'strict-dynamic'", "'nonce-{{nonce}}'"],
        'script-src-attr': ["'none'"],
        'style-src': ["'self'", "'nonce-{{nonce}}'"],
        'img-src': ["'self'", 'data:', 'blob:', 'https://media.tlne.fr'],
        'font-src': ["'self'"],
        'connect-src': ["'self'"],
        'upgrade-insecure-requests': true,
      },
      strictTransportSecurity: { maxAge: 31536000, includeSubdomains: true },
      crossOriginEmbedderPolicy: false,
      crossOriginOpenerPolicy: 'same-origin',
      crossOriginResourcePolicy: 'same-origin',
      referrerPolicy: 'strict-origin-when-cross-origin',
      xFrameOptions: 'DENY',
      xContentTypeOptions: 'nosniff',
      permissionsPolicy: {
        camera: [],
        microphone: [],
        geolocation: [],
        'display-capture': [],
        fullscreen: ['self'],
      },
    },
    // Envois d'images (carte, illustrations) : 50 Mo, aligné sur ka-proxy.
    requestSizeLimiter: {
      maxRequestSizeInBytes: 2_000_000,
      maxUploadFileRequestInBytes: 50_000_000,
    },
    // Derrière ka-proxy, toutes les requêtes semblent venir de la même IP : la limitation
    // de débit est faite par l'API (connexion, installation) à partir de X-Real-IP, écrasé par ka-proxy.
    rateLimiter: false,
    // Le contenu riche des fiches contient légitimement du balisage : la validation
    // et l'assainissement sont faits côté API, pas par un filtre XSS générique.
    xssValidator: false,
    hidePoweredBy: true,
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
