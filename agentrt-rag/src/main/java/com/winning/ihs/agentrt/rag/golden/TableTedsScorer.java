package com.winning.ihs.agentrt.rag.golden;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.List;

public class TableTedsScorer {

    private TableTedsScorer() {}

    public static double computeTeds(String predictedHtml, String goldenHtml) {
        return compute(predictedHtml, goldenHtml, false);
    }

    public static double computeTedsS(String predictedHtml, String goldenHtml) {
        return compute(predictedHtml, goldenHtml, true);
    }

    private static double compute(String predictedHtml, String goldenHtml, boolean structureOnly) {
        TNode predicted = parseTable(predictedHtml, structureOnly);
        TNode golden = parseTable(goldenHtml, structureOnly);
        int maxSize = Math.max(size(predicted), size(golden));
        if (maxSize == 0) return 1.0;
        double distance = treeDistance(predicted, golden, structureOnly);
        return Math.max(0.0, 1.0 - distance / maxSize);
    }

    static String normalizeHtml(String html) {
        TNode table = parseTable(html, false);
        StringBuilder out = new StringBuilder();
        render(table, out);
        return out.toString();
    }

    private static TNode parseTable(String html, boolean structureOnly) {
        if (html == null || html.isBlank()) return null;
        Element table = Jsoup.parseBodyFragment(html).selectFirst("table");
        if (table == null) return null;
        return toNode(table, structureOnly);
    }

    private static TNode toNode(Node node, boolean structureOnly) {
        if (node instanceof TextNode textNode) {
            String text = ScoringUtils.normalizeText(textNode.text());
            if (text.isBlank() || structureOnly) return null;
            return new TNode("#text", text, List.of());
        }
        if (!(node instanceof Element element)) return null;
        String tag = element.tagName().toLowerCase();
        String label = tag;
        if ("td".equals(tag) || "th".equals(tag)) {
            label = tag + ":" + element.attr("rowspan") + ":" + element.attr("colspan");
        }
        List<TNode> children = new ArrayList<>();
        for (Node child : element.childNodes()) {
            TNode childNode = toNode(child, structureOnly);
            if (childNode != null) children.add(childNode);
        }
        return new TNode(label, "", children);
    }

    private static double treeDistance(TNode a, TNode b, boolean structureOnly) {
        if (a == null && b == null) return 0;
        if (a == null) return size(b);
        if (b == null) return size(a);
        double cost = substitutionCost(a, b, structureOnly);
        return cost + childrenDistance(a.children(), b.children(), structureOnly);
    }

    private static double childrenDistance(List<TNode> a, List<TNode> b, boolean structureOnly) {
        int m = a.size();
        int n = b.size();
        double[][] dp = new double[m + 1][n + 1];
        for (int i = 1; i <= m; i++) dp[i][0] = dp[i - 1][0] + size(a.get(i - 1));
        for (int j = 1; j <= n; j++) dp[0][j] = dp[0][j - 1] + size(b.get(j - 1));
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                double del = dp[i - 1][j] + size(a.get(i - 1));
                double ins = dp[i][j - 1] + size(b.get(j - 1));
                double sub = dp[i - 1][j - 1] + treeDistance(a.get(i - 1), b.get(j - 1), structureOnly);
                dp[i][j] = Math.min(Math.min(del, ins), sub);
            }
        }
        return dp[m][n];
    }

    private static double substitutionCost(TNode a, TNode b, boolean structureOnly) {
        if (!a.label().equals(b.label())) return 1.0;
        if (structureOnly || a.text().isBlank() && b.text().isBlank()) return 0.0;
        return 1.0 - ScoringUtils.ned(a.text(), b.text());
    }

    private static int size(TNode node) {
        if (node == null) return 0;
        int total = 1;
        for (TNode child : node.children()) total += size(child);
        return total;
    }

    private static void render(TNode node, StringBuilder out) {
        if (node == null) return;
        out.append(node.label());
        if (!node.text().isBlank()) out.append("=").append(node.text());
        out.append("[");
        for (TNode child : node.children()) render(child, out);
        out.append("]");
    }

    private record TNode(String label, String text, List<TNode> children) {}
}
