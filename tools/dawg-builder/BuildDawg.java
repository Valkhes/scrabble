import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Compiles a word list (one word per line, letters A-Z) into a minimal DAWG binary file.
 *
 * Usage: java BuildDawg.java input.txt output.dawg
 *
 * Output format (big-endian):
 *   int magic = 0x44415747 ("DAWG")
 *   int edgeCount
 *   int rootIndex            (index of the root node's first edge)
 *   int[edgeCount] edges
 *
 * Edge layout: bits 0-4 letter (0=A..25=Z), bit 5 = target node ends a word,
 *              bit 6 = last edge of its node, bits 7-31 = index of the target node's
 *              first edge (0 = no children). Edge 0 is reserved and unused.
 *
 * Words shorter than 2 or longer than 15 letters are dropped (they cannot be played).
 */
public class BuildDawg {
    static final class Node {
        boolean terminal;
        final ArrayList<Character> labels = new ArrayList<>();
        final ArrayList<Node> children = new ArrayList<>();
        int id = -1;

        /** Structural signature; children are already registered, so their ids are final. */
        String signature() {
            StringBuilder sb = new StringBuilder(terminal ? "1" : "0");
            for (int i = 0; i < labels.size(); i++) {
                sb.append(labels.get(i)).append(children.get(i).id).append(',');
            }
            return sb.toString();
        }
    }

    private static final HashMap<String, Node> register = new HashMap<>();
    /** Path of not-yet-minimized nodes: {parent, child} pairs, deepest on top. */
    private static final ArrayDeque<Node[]> unchecked = new ArrayDeque<>();
    private static int nextId = 0;

    /** Daciuk's incremental minimization for sorted input. */
    private static void minimize(int downTo) {
        while (unchecked.size() > downTo) {
            Node[] pair = unchecked.pop();
            Node parent = pair[0];
            Node child = pair[1];
            String sig = child.signature();
            Node existing = register.get(sig);
            if (existing != null) {
                parent.children.set(parent.children.size() - 1, existing);
            } else {
                child.id = nextId++;
                register.put(sig, child);
            }
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            System.err.println("Usage: java BuildDawg.java input.txt output.dawg");
            System.exit(1);
        }
        TreeSet<String> words = new TreeSet<>();
        for (String line : Files.readAllLines(Paths.get(args[0]), StandardCharsets.UTF_8)) {
            String w = line.trim().toUpperCase(Locale.ROOT);
            if (w.length() >= 2 && w.length() <= 15 && w.matches("[A-Z]+")) words.add(w);
        }
        System.out.println("Words kept: " + words.size());

        Node root = new Node();
        String previous = "";
        for (String w : words) {
            int common = 0;
            while (common < w.length() && common < previous.length()
                    && w.charAt(common) == previous.charAt(common)) {
                common++;
            }
            minimize(common);
            Node node = unchecked.isEmpty() ? root : unchecked.peek()[1];
            for (int i = common; i < w.length(); i++) {
                Node n = new Node();
                node.labels.add(w.charAt(i));
                node.children.add(n);
                unchecked.push(new Node[]{node, n});
                node = n;
            }
            node.terminal = true;
            previous = w;
        }
        minimize(0);
        System.out.println("Nodes: " + (register.size() + 1));

        // Serialization: every node with children gets a contiguous block of edges.
        IdentityHashMap<Node, Integer> firstEdge = new IdentityHashMap<>();
        ArrayList<Node> order = new ArrayList<>();
        ArrayDeque<Node> queue = new ArrayDeque<>();
        int next = 1;
        firstEdge.put(root, next);
        next += root.labels.size();
        order.add(root);
        queue.add(root);
        while (!queue.isEmpty()) {
            Node n = queue.poll();
            for (Node child : n.children) {
                if (firstEdge.containsKey(child)) continue;
                if (child.labels.isEmpty()) {
                    firstEdge.put(child, 0);
                } else {
                    firstEdge.put(child, next);
                    next += child.labels.size();
                    order.add(child);
                    queue.add(child);
                }
            }
        }
        int[] edges = new int[next];
        for (Node n : order) {
            int base = firstEdge.get(n);
            for (int i = 0; i < n.labels.size(); i++) {
                Node child = n.children.get(i);
                edges[base + i] = (n.labels.get(i) - 'A')
                        | (child.terminal ? 32 : 0)
                        | (i == n.labels.size() - 1 ? 64 : 0)
                        | (firstEdge.get(child) << 7);
            }
        }
        System.out.println("Edges: " + edges.length);

        try (DataOutputStream out = new DataOutputStream(
                new BufferedOutputStream(new FileOutputStream(args[1])))) {
            out.writeInt(0x44415747);
            out.writeInt(edges.length);
            out.writeInt(firstEdge.get(root));
            for (int e : edges) out.writeInt(e);
        }
        System.out.println("Written: " + args[1]);
    }
}
