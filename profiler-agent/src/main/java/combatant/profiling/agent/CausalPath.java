/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.profiling.agent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Computes a maximum observed interval-coverage chain in a single frame window.
 * A lane is a Java thread (positive) or an independently observed GPU region (negative).
 * Cross-lane links must move strictly forward in the capture clock. Gaps and causal links
 * have zero weight; the result is neither runnable CPU time nor a complete critical path.
 */
final class CausalPath {
    record Point(long lane, long nanos) {}
    record Interval(long lane, long begin, long end, int priority, String kind, long id, String source) {}
    record Link(Point from, Point to, String kind, long id, boolean estimated) {}
    record Step(Point from, Point to, String kind, long id, String source, long weight, boolean estimated) {}
    record Result(long coverage, long cpuCoverage, long gpuCoverage, long estimatedCoverage,
                  int links, int estimatedLinks, List<Step> steps) {}
    record Analysis(Result present, Result gpu, int points) {}

    private static final Comparator<Point> ORDER = Comparator.comparingLong(Point::nanos).thenComparingLong(Point::lane);
    private static final Comparator<Interval> ACTIVE_ORDER = Comparator.comparingInt(Interval::priority).reversed()
            .thenComparingLong(i -> i.end - i.begin).thenComparingLong(Interval::id).thenComparing(Interval::kind)
            .thenComparing(Interval::source, Comparator.nullsFirst(Comparator.naturalOrder()));

    private static final class Node {
        final Point point;
        final List<Edge> outgoing = new ArrayList<>();
        long score, cpu, gpu, estimatedCoverage;
        int links, estimatedLinks;
        Edge previous;

        Node(Point point) { this.point = point; }
    }

    private record Edge(Node from, Node to, Step step) {}

    static boolean validLink(Link link) {
        return link.from.lane != 0 && link.to.lane != 0 && link.from.nanos < link.to.nanos;
    }

    static Analysis analyze(long begin, long end, long renderThread, List<Interval> intervals, List<Link> links) {
        if (renderThread <= 0 || end <= begin) throw new IllegalArgumentException("Invalid frame window");
        var lanes = new TreeMap<Long, TreeSet<Long>>();
        var byLane = new HashMap<Long, List<Interval>>();
        addPoint(lanes, new Point(renderThread, begin));
        addPoint(lanes, new Point(renderThread, end));
        for (Interval v : intervals) {
            if (v.lane == 0 || v.end <= v.begin || v.end <= begin || v.begin >= end) continue;
            byLane.computeIfAbsent(v.lane, ignored -> new ArrayList<>()).add(v);
            addPoint(lanes, new Point(v.lane, Math.max(begin, v.begin)));
            addPoint(lanes, new Point(v.lane, Math.min(end, v.end)));
        }
        for (Link link : links) {
            if (!validLink(link) || link.from.nanos < begin || link.to.nanos > end) continue;
            addPoint(lanes, link.from);
            addPoint(lanes, link.to);
        }
        var nodes = new TreeMap<Point, Node>(ORDER);
        lanes.forEach((lane, times) -> {
            for (long time : times) {
                var point = new Point(lane, time);
                nodes.put(point, new Node(point));
            }
        });
        lanes.forEach((lane, times) -> {
            var ordered = new ArrayList<>(byLane.getOrDefault(lane, List.of()));
            ordered.sort(Comparator.comparingLong(Interval::begin));
            var active = new PriorityQueue<>(ACTIVE_ORDER);
            Long previous = null;
            int index = 0;
            for (long time : times) {
                if (previous != null) {
                    while (index < ordered.size() && ordered.get(index).begin <= previous) active.add(ordered.get(index++));
                    while (!active.isEmpty() && active.peek().end <= previous) active.remove();
                    Interval v = active.peek();
                    Point from = new Point(lane, previous), to = new Point(lane, time);
                    long weight = v == null ? 0 : time - previous;
                    addEdge(nodes, new Step(from, to, v == null ? "UNOBSERVED_GAP" : v.kind,
                            v == null ? 0 : v.id, v == null ? "" : v.source, weight,
                            v != null && (lane < 0 || "JVM_WAIT_ESTIMATE".equals(v.kind) || "GC_PAUSE_ESTIMATE".equals(v.kind))));
                }
                previous = time;
            }
        });
        for (Link link : links) {
            if (!validLink(link) || link.from.nanos < begin || link.to.nanos > end) continue;
            addEdge(nodes, new Step(link.from, link.to, link.kind, link.id, "", 0, link.estimated));
        }
        // Every lane may be an independent source. A worker can contribute to the present
        // target only through a recorded join (or another explicitly supplied causal link).
        Node gpu = null;
        for (Node node : nodes.values()) {
            if (node.point.lane < 0 && node.gpu > 0 && (gpu == null || better(node, gpu))) gpu = node;
            for (Edge edge : node.outgoing) {
                Node next = edge.to;
                Step step = edge.step;
                long score = node.score + step.weight;
                boolean crossLane = step.from.lane != step.to.lane;
                int crossed = node.links + (crossLane ? 1 : 0);
                int estimated = node.estimatedLinks + (crossLane && step.estimated ? 1 : 0);
                if (score > next.score || score == next.score &&
                        (estimated < next.estimatedLinks || estimated == next.estimatedLinks && crossed > next.links)) {
                    next.score = score;
                    next.cpu = node.cpu + (step.from.lane > 0 ? step.weight : 0);
                    next.gpu = node.gpu + (step.from.lane < 0 ? step.weight : 0);
                    next.estimatedCoverage = node.estimatedCoverage + (step.estimated ? step.weight : 0);
                    next.links = crossed;
                    next.estimatedLinks = estimated;
                    next.previous = edge;
                }
            }
        }
        return new Analysis(result(nodes.get(new Point(renderThread, end))), gpu == null ? null : result(gpu), nodes.size());
    }

    private static boolean better(Node a, Node b) {
        if (a.score != b.score) return a.score > b.score;
        if (a.estimatedLinks != b.estimatedLinks) return a.estimatedLinks < b.estimatedLinks;
        return a.links > b.links;
    }

    private static void addPoint(Map<Long, TreeSet<Long>> lanes, Point point) {
        lanes.computeIfAbsent(point.lane, ignored -> new TreeSet<>()).add(point.nanos);
    }

    private static void addEdge(Map<Point, Node> nodes, Step step) {
        Node from = nodes.get(step.from), to = nodes.get(step.to);
        if (from != null && to != null) from.outgoing.add(new Edge(from, to, step));
    }

    private static Result result(Node terminal) {
        var path = new ArrayList<Step>();
        for (Node node = terminal; node.previous != null; node = node.previous.from) path.add(node.previous.step);
        java.util.Collections.reverse(path);
        return new Result(terminal.score, terminal.cpu, terminal.gpu, terminal.estimatedCoverage,
                terminal.links, terminal.estimatedLinks, List.copyOf(path));
    }
}
