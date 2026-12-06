package fr.tlne.api.editorial.markdown;

import org.commonmark.node.CustomNode;

/** Mention {@code [[fiche:id|libellé]]} : lien vers une fiche par son identifiant stable. */
public final class MentionNode extends CustomNode {

    private final String targetId;
    private final String label;

    MentionNode(String targetId, String label) {
        this.targetId = targetId;
        this.label = label;
    }

    public String targetId() { return targetId; }

    /** Libellé de secours écrit par l'auteur, ou null. Jamais utilisé comme identifiant. */
    public String label() { return label; }
}
