import { describe, expect, it } from 'vitest'
import { adminRedirect, isAdminPath } from '../app/utils/admin-redirect'

const anonymous = { authenticated: false, username: null, setupAvailable: false }
const installable = { authenticated: false, username: null, setupAvailable: true }
const owner = { authenticated: true, username: 'franz', setupAvailable: false }

describe('adminRedirect', () => {
  it('envoie un visiteur vers la connexion, ou vers l’installation tant qu’elle est ouverte', () => {
    expect(adminRedirect(anonymous, '/admin')).toBe('/admin/connexion')
    expect(adminRedirect(anonymous, '/admin/installation')).toBe('/admin/connexion')
    expect(adminRedirect(anonymous, '/admin/connexion')).toBeNull()
    expect(adminRedirect(installable, '/admin/connexion')).toBe('/admin/installation')
    expect(adminRedirect(installable, '/admin/installation/')).toBeNull()
  })

  it('laisse le propriétaire dans l’administration', () => {
    expect(adminRedirect(owner, '/admin')).toBeNull()
    expect(adminRedirect(owner, '/admin/fiches')).toBeNull()
    expect(adminRedirect(owner, '/admin/connexion')).toBe('/admin')
  })
})

describe('isAdminPath', () => {
  it('ne vise que /admin et ses sous-pages', () => {
    expect(isAdminPath('/admin')).toBe(true)
    expect(isAdminPath('/admin/connexion')).toBe(true)
    expect(isAdminPath('/administratif')).toBe(false)
    expect(isAdminPath('/')).toBe(false)
  })
})
