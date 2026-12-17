package com.feedguard.app;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One pass over the visible screen of the app in front: view IDs, text and bounds. */
final class Snap {
    static final class Node {
        final AccessibilityNodeInfo info;
        final String id;      // short id, e.g. "feed_tab", or "" when none
        final String text;    // text, else "" (never null)
        final String desc;    // content description, else ""
        final String cls;
        final Rect r = new Rect();

        Node(AccessibilityNodeInfo n) {
            info = n;
            String full = n.getViewIdResourceName();
            id = full == null ? "" : full.substring(full.indexOf('/') + 1);
            CharSequence t = n.getText();
            text = t == null ? "" : t.toString().trim();
            CharSequence d = n.getContentDescription();
            desc = d == null ? "" : d.toString().trim();
            CharSequence c = n.getClassName();
            cls = c == null ? "" : c.toString();
            n.getBoundsInScreen(r);
        }
    }

    final String pkg;
    final int w, h;
    final List<Node> nodes = new ArrayList<>();
    final Map<String, List<Node>> byId = new HashMap<>();

    Snap(AccessibilityNodeInfo root, int w, int h) {
        this.w = w;
        this.h = h;
        CharSequence p = root.getPackageName();
        pkg = p == null ? "" : p.toString();
        ArrayDeque<AccessibilityNodeInfo> stack = new ArrayDeque<>();
        stack.push(root);
        int budget = 3000;
        while (!stack.isEmpty() && budget-- > 0) {
            AccessibilityNodeInfo n = stack.pop();
            if (n.isVisibleToUser()) {
                Node x = new Node(n);
                if (x.r.width() > 0 && x.r.height() > 0) {
                    nodes.add(x);
                    if (!x.id.isEmpty()) {
                        List<Node> l = byId.get(x.id);
                        if (l == null) byId.put(x.id, l = new ArrayList<>());
                        l.add(x);
                    }
                }
            }
            for (int i = n.getChildCount() - 1; i >= 0; i--) {
                AccessibilityNodeInfo c = n.getChild(i);
                if (c != null) stack.push(c);
            }
        }
    }

    boolean has(String id) { return byId.containsKey(id); }

    Node first(String id) {
        List<Node> l = byId.get(id);
        return l == null ? null : l.get(0);
    }

    boolean hasContaining(String... parts) {
        for (String id : byId.keySet())
            for (String part : parts)
                if (id.contains(part)) return true;
        return false;
    }

    /** True when the node or a child up to two levels down reports itself selected. */
    static boolean selected(AccessibilityNodeInfo n, int depth) {
        if (n == null) return false;
        if (n.isSelected()) return true;
        if (depth <= 0) return false;
        for (int i = 0; i < n.getChildCount(); i++)
            if (selected(n.getChild(i), depth - 1)) return true;
        return false;
    }

    /** Text dump of the screen, for tuning the rules when an app update breaks them. */
    String report(String verdict) {
        StringBuilder b = new StringBuilder();
        b.append("Feed Guard screen report\napp: ").append(pkg)
                .append("\nscreen: ").append(w).append('x').append(h)
                .append("\nverdict: ").append(verdict).append('\n');
        int lines = 0;
        for (Node n : nodes) {
            if (n.id.isEmpty() && n.text.isEmpty() && n.desc.isEmpty()) continue;
            if (++lines > 400) { b.append("…\n"); break; }
            b.append(n.r.top).append('-').append(n.r.bottom).append(' ');
            if (!n.id.isEmpty()) b.append('#').append(n.id).append(' ');
            if (n.info.isSelected()) b.append("[sel] ");
            if (!n.desc.isEmpty()) b.append("d=\"").append(clip(n.desc)).append("\" ");
            if (!n.text.isEmpty()) b.append("t=\"").append(clip(n.text)).append("\" ");
            b.append(n.cls.substring(n.cls.lastIndexOf('.') + 1)).append('\n');
        }
        return b.toString();
    }

    private static String clip(String s) {
        s = s.replace('\n', ' ');
        return s.length() > 60 ? s.substring(0, 60) + "…" : s;
    }
}
