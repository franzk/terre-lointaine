package fr.tlne.api.editorial.markdown;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Code;
import org.commonmark.node.CustomNode;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.NodeRenderer;
import org.commonmark.renderer.html.HtmlNodeRendererContext;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.html.HtmlWriter;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

/**
 * Contenu riche portable des fiches (contrat JSON) : Markdown + mentions {@code [[fiche:id|libellé]]}.
 *
 * <p>Les mentions sont reconnues hors code et hors échappement ({@code \[[fiche:…]]}) : elles sont
 * d'abord remplacées par des marqueurs privés, puis restaurées telles quelles dans le code.
 * Le HTML produit est échappé par commonmark puis assaini par une liste blanche (OWASP).
 */
public final class EditorialMarkdown {

    /** Identifiant du contrat ; le libellé ne contient ni crochet fermant ni retour à la ligne. */
    private static final Pattern MENTION =
        Pattern.compile("(?<!\\\\)\\[\\[fiche:([a-z0-9][a-z0-9_-]{0,127})(?:\\|([^\\]\\n]{0,300}))?]]");
    private static final char OPEN = '';
    private static final char CLOSE = '';
    private static final Pattern SENTINEL = Pattern.compile(OPEN + "(\\d+)" + CLOSE);
    private static final int EXCERPT_LENGTH = 200;

    private static final Parser PARSER = Parser.builder().build();

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
        .allowElements("p", "h1", "h2", "h3", "h4", "h5", "h6", "strong", "em", "ul", "ol", "li",
            "blockquote", "code", "pre", "hr", "br", "a", "span")
        .allowAttributes("href").onElements("a")
        .allowAttributes("start").matching(Pattern.compile("\\d{1,9}")).onElements("ol")
        .allowAttributes("class").matching(Pattern.compile("mention(?: mention--hidden)?")).onElements("a", "span")
        .allowStandardUrlProtocols()
        .requireRelsOnLinks("noopener", "noreferrer")
        .toFactory();

    private EditorialMarkdown() {}

    /** Ce que contient un texte, pour la validation de l'import. */
    public record Analysis(Set<String> mentionTargets, List<String> imageDestinations,
                           List<String> linkDestinations, boolean containsHtml) {}

    /** Cible publique ou de travail d'une mention : lien et titre courant. */
    public record MentionTarget(String href, String title) {}

    public static Analysis analyse(String markdown) {
        Node document = parse(markdown);
        Set<String> mentions = new LinkedHashSet<>();
        List<String> images = new ArrayList<>();
        List<String> links = new ArrayList<>();
        boolean[] html = {false};
        document.accept(new AbstractVisitor() {
            @Override public void visit(CustomNode node) {
                if (node instanceof MentionNode mention) mentions.add(mention.targetId());
                visitChildren(node);
            }
            @Override public void visit(Image image) {
                images.add(image.getDestination());
                visitChildren(image);
            }
            @Override public void visit(Link link) {
                links.add(link.getDestination());
                visitChildren(link);
            }
            @Override public void visit(HtmlInline node) { html[0] = true; }
            @Override public void visit(HtmlBlock node) { html[0] = true; }
        });
        return new Analysis(mentions, images, links, html[0]);
    }

    /** Vrai si la destination d'un lien ordinaire est sûre (http, https, mailto, ou chemin du site). */
    public static boolean isSafeLink(String destination) {
        String d = destination == null ? "" : destination.strip().toLowerCase();
        if (d.startsWith("//")) return false;
        return d.startsWith("https://") || d.startsWith("http://") || d.startsWith("mailto:")
            || d.startsWith("/") || d.startsWith("#");
    }

    /**
     * HTML assaini. {@code resolve} donne la cible d'une mention, ou vide si elle ne doit pas être liée
     * (fiche non publiée) : la mention devient alors un libellé neutre, sans lien ni identifiant.
     */
    public static String toHtml(String markdown, Function<String, Optional<MentionTarget>> resolve) {
        HtmlRenderer renderer = HtmlRenderer.builder()
            .escapeHtml(true)
            .sanitizeUrls(true)
            .nodeRendererFactory(context -> new MentionRenderer(context, resolve))
            .nodeRendererFactory(ImageAsText::new)
            .build();
        return POLICY.sanitize(renderer.render(parse(markdown)));
    }

    /** Texte brut court (aperçus de liste) ; les mentions deviennent leur libellé. */
    public static String excerpt(String markdown, Map<String, String> titles) {
        StringBuilder text = new StringBuilder();
        parse(markdown).accept(new AbstractVisitor() {
            @Override public void visit(Text node) { text.append(node.getLiteral()); }
            @Override public void visit(Code node) { text.append(node.getLiteral()); }
            @Override public void visit(CustomNode node) {
                if (node instanceof MentionNode mention) text.append(mentionText(mention, titles.get(mention.targetId())));
            }
            @Override public void visit(org.commonmark.node.SoftLineBreak node) { text.append(' '); }
            @Override public void visit(org.commonmark.node.HardLineBreak node) { text.append(' '); }
            @Override public void visit(org.commonmark.node.Paragraph node) { visitChildren(node); text.append(' '); }
            @Override public void visit(org.commonmark.node.Heading node) { visitChildren(node); text.append(' '); }
            @Override public void visit(FencedCodeBlock node) {}
            @Override public void visit(IndentedCodeBlock node) {}
            @Override public void visit(Image node) {}
        });
        String plain = text.toString().replaceAll("\\s+", " ").strip();
        if (plain.length() <= EXCERPT_LENGTH) return plain;
        int cut = plain.lastIndexOf(' ', EXCERPT_LENGTH);
        return plain.substring(0, cut > EXCERPT_LENGTH / 2 ? cut : EXCERPT_LENGTH).strip() + "…";
    }

    private static String mentionText(MentionNode mention, String title) {
        return title != null ? title : fallbackLabel(mention.label());
    }

    /** Libellé de secours d'une mention non liée : celui de l'auteur, sinon « … » (jamais l'identifiant). */
    private static String fallbackLabel(String label) {
        return label != null && !label.isBlank() ? label.strip() : "…";
    }

    // --- Analyse ---

    private static Node parse(String markdown) {
        String source = markdown == null ? "" : markdown.replace(OPEN, ' ').replace(CLOSE, ' ');
        List<String[]> found = new ArrayList<>();
        Matcher matcher = MENTION.matcher(source);
        StringBuilder marked = new StringBuilder();
        while (matcher.find()) {
            found.add(new String[] {matcher.group(1), matcher.group(2), matcher.group()});
            matcher.appendReplacement(marked, Matcher.quoteReplacement(OPEN + String.valueOf(found.size() - 1) + CLOSE));
        }
        matcher.appendTail(marked);
        Node document = PARSER.parse(marked.toString());
        if (!found.isEmpty()) document.accept(new SentinelResolver(found));
        return document;
    }

    /** Remplace les marqueurs : mention dans le texte, texte d'origine partout ailleurs. */
    private static final class SentinelResolver extends AbstractVisitor {
        private final List<String[]> found;

        SentinelResolver(List<String[]> found) { this.found = found; }

        private String restore(String s) {
            if (s == null) return null;
            Matcher m = SENTINEL.matcher(s);
            StringBuilder out = new StringBuilder();
            while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(original(m.group(1))[2]));
            m.appendTail(out);
            return out.toString();
        }

        private String[] original(String index) { return found.get(Integer.parseInt(index)); }

        @Override public void visit(Text text) {
            String literal = text.getLiteral();
            Matcher m = SENTINEL.matcher(literal);
            if (!m.find()) return;
            boolean insideLink = false;
            for (Node p = text.getParent(); p != null; p = p.getParent()) {
                if (p instanceof Link || p instanceof Image) { insideLink = true; break; }
            }
            int last = 0;
            m.reset();
            while (m.find()) {
                if (m.start() > last) text.insertBefore(new Text(literal.substring(last, m.start())));
                String[] mention = original(m.group(1));
                if (insideLink) {
                    // Pas de lien dans un lien : libellé seul, jamais l'identifiant (fiche peut-être non publiée).
                    text.insertBefore(new Text(fallbackLabel(mention[1])));
                } else {
                    text.insertBefore(new MentionNode(mention[0], mention[1]));
                }
                last = m.end();
            }
            if (last < literal.length()) text.insertBefore(new Text(literal.substring(last)));
            text.unlink();
        }

        @Override public void visit(Code code) { code.setLiteral(restore(code.getLiteral())); }
        @Override public void visit(FencedCodeBlock block) { block.setLiteral(restore(block.getLiteral())); }
        @Override public void visit(IndentedCodeBlock block) { block.setLiteral(restore(block.getLiteral())); }
        @Override public void visit(HtmlInline html) { html.setLiteral(restore(html.getLiteral())); }
        @Override public void visit(HtmlBlock html) { html.setLiteral(restore(html.getLiteral())); }
        @Override public void visit(Link link) {
            link.setDestination(restore(link.getDestination()));
            link.setTitle(restore(link.getTitle()));
            visitChildrenSafely(link);
        }
        @Override public void visit(Image image) {
            image.setDestination(restore(image.getDestination()));
            image.setTitle(restore(image.getTitle()));
            visitChildrenSafely(image);
        }
        @Override protected void visitChildren(Node parent) { visitChildrenSafely(parent); }

        /** Les nœuds Text sont remplacés pendant la visite : on mémorise le suivant avant. */
        private void visitChildrenSafely(Node parent) {
            Node node = parent.getFirstChild();
            while (node != null) {
                Node next = node.getNext();
                node.accept(this);
                node = next;
            }
        }
    }

    // --- Rendu ---

    private static final class MentionRenderer implements NodeRenderer {
        private final HtmlWriter html;
        private final Function<String, Optional<MentionTarget>> resolve;

        MentionRenderer(HtmlNodeRendererContext context, Function<String, Optional<MentionTarget>> resolve) {
            this.html = context.getWriter();
            this.resolve = resolve;
        }

        @Override public Set<Class<? extends Node>> getNodeTypes() { return Set.of(MentionNode.class); }

        @Override public void render(Node node) {
            MentionNode mention = (MentionNode) node;
            Optional<MentionTarget> target = resolve.apply(mention.targetId());
            if (target.isPresent()) {
                html.tag("a", attributes("href", target.get().href(), "class", "mention"));
                html.text(target.get().title());
                html.tag("/a");
            } else {
                html.tag("span", attributes("class", "mention mention--hidden"));
                html.text(mentionText(mention, null));
                html.tag("/span");
            }
        }
    }

    /** Attributs dans l'ordre donné (HTML stable d'un rendu à l'autre). */
    private static Map<String, String> attributes(String... pairs) {
        Map<String, String> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    /** Pas encore de médias : une image est rendue par son texte alternatif. */
    private static final class ImageAsText implements NodeRenderer {
        private final HtmlNodeRendererContext context;

        ImageAsText(HtmlNodeRendererContext context) { this.context = context; }

        @Override public Set<Class<? extends Node>> getNodeTypes() { return Set.of(Image.class); }

        @Override public void render(Node node) {
            Node child = node.getFirstChild();
            while (child != null) {
                context.render(child);
                child = child.getNext();
            }
        }
    }
}
