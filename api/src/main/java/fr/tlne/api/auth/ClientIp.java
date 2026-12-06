package fr.tlne.api.auth;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Adresse du visiteur. ka-proxy écrase X-Real-IP avec l'adresse TCP réelle
 * (proxy_set_header X-Real-IP $remote_addr) et Nuxt la relaie : le navigateur ne peut pas la forger.
 * L'API n'est joignable que par Nuxt (réseau Docker interne). X-Forwarded-For, lui, vient du
 * navigateur et est retiré par le relais.
 */
public final class ClientIp {

    private ClientIp() {}

    public static String of(HttpServletRequest request) {
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank() && realIp.length() <= 45) return realIp.strip();
        return request.getRemoteAddr();
    }
}
