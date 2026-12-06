package fr.tlne.api.editorial.markdown;

import static org.assertj.core.api.Assertions.assertThat;

import fr.tlne.api.editorial.markdown.EditorialMarkdown.MentionTarget;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EditorialMarkdownTests {

    private static String publicHtml(String markdown) {
        return EditorialMarkdown.toHtml(markdown, id -> "a".equals(id)
            ? Optional.of(new MentionTarget("/fiches/a", "Titre <A>")) : Optional.empty());
    }

    @Test
    void mentionsAreFoundOutsideCodeAndEscapesOnly() {
        var analysis = EditorialMarkdown.analyse("""
            Voir [[fiche:a|A]] et [[fiche:b]].
            `[[fiche:c]]` \\[[fiche:d]]

                [[fiche:e]]
            """);
        assertThat(analysis.mentionTargets()).containsExactly("a", "b");
    }

    @Test
    void publishedMentionUsesTheCurrentTitleAndOthersStayNeutral() {
        String html = publicHtml("[[fiche:a|Ancien]] puis [[fiche:secret|Libellé]] et [[fiche:x]]");
        assertThat(html).contains("href=\"/fiches/a\"").contains("class=\"mention\"")
            .contains("Titre &lt;A&gt;")
            .contains("<span class=\"mention mention--hidden\">Libellé</span>")
            .contains("<span class=\"mention mention--hidden\">&#x2026;</span>")
            .doesNotContain("secret").doesNotContain("fiche:x");
    }

    @Test
    void codeKeepsTheMentionSyntaxVerbatim() {
        assertThat(publicHtml("`[[fiche:a]]`")).contains("<code>[[fiche:a]]</code>");
    }

    @Test
    void rawHtmlAndDangerousLinksDoNotSurvive() {
        String html = publicHtml("<script>alert(1)</script>\n\n[x](javascript:alert(1)) <img src=x onerror=alert(1)>");
        assertThat(html).doesNotContain("<script").doesNotContain("javascript:").doesNotContain("onerror=\"")
            .doesNotContain("<img");
        assertThat(EditorialMarkdown.analyse("<b>x</b>").containsHtml()).isTrue();
        assertThat(EditorialMarkdown.isSafeLink("javascript:alert(1)")).isFalse();
        assertThat(EditorialMarkdown.isSafeLink("//evil.example")).isFalse();
        assertThat(EditorialMarkdown.isSafeLink("https://exemple.fr")).isTrue();
    }

    @Test
    void mentionInsideALinkBecomesPlainText() {
        assertThat(publicHtml("[voir [[fiche:a|A]]](https://exemple.fr)")).doesNotContain("/fiches/a");
    }

    @Test
    void excerptIsPlainAndShort() {
        String excerpt = EditorialMarkdown.excerpt("# Titre\n\nUn **texte** avec [[fiche:a|une mention]]. " + "mot ".repeat(80),
            Map.of());
        assertThat(excerpt).startsWith("Titre Un texte avec une mention.").endsWith("…");
        assertThat(excerpt.length()).isLessThanOrEqualTo(201);
    }
}
