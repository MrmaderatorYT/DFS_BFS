package com.ccs.test;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;


public class Main {

    // -------------------------------
    // Клас Graph (матриця суміжності)
    // -------------------------------
    public static class Graph {
        public final int n;
        public final int[][] adjMatrix;

        public Graph(int n) {
            this.n = n;
            this.adjMatrix = new int[n][n];
        }

        public void addEdge(int u, int v) {
            if (u != v) {
                adjMatrix[u][v] = 1;
                adjMatrix[v][u] = 1;
            }
        }

        public List<List<Integer>> toAdjList() {
            List<List<Integer>> adj = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                List<Integer> row = new ArrayList<>();
                for (int j = 0; j < n; j++) {
                    if (adjMatrix[i][j] != 0) row.add(j);
                }
                adj.add(row);
            }
            return adj;
        }
    }

    // -------------------------------
    // Генерація випадкового графа
    // -------------------------------
    public static Graph generateRandomGraph(int n, int density, Random rnd) {
        Graph g = new Graph(n);
        int maxEdges = n * (n - 1) / 2;
        int targetEdges = (int) (maxEdges * (density / 100.0));
        // Зберігаємо унікальні ребра як long (min<<32 | max)
        Set<Long> edges = new HashSet<>(targetEdges * 2);

        while (edges.size() < targetEdges) {
            int u = rnd.nextInt(n);
            int v = rnd.nextInt(n);
            if (u == v) continue;
            int a = Math.min(u, v);
            int b = Math.max(u, v);
            long key = (((long) a) << 32) | (b & 0xffffffffL);
            if (edges.add(key)) {
                g.addEdge(a, b);
            }
        }
        return g;
    }

    // -------------------------------
    // BFS worker (Callable<boolean[]>)
    // -------------------------------
    public static class BFSWorker implements Callable<boolean[]> {
        private final Object graphData; // either int[][] or List<List<Integer>>
        private final int start;
        private final String repType;

        public BFSWorker(Object graphData, int start, String repType) {
            this.graphData = graphData;
            this.start = start;
            this.repType = repType;
        }

        @Override
        public boolean[] call() {
            int n = (repType.equals("matrix")) ? ((int[][]) graphData).length : ((List<?>) graphData).size();
            boolean[] visited = new boolean[n];
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            visited[start] = true;
            queue.add(start);

            while (!queue.isEmpty()) {
                int node = queue.poll();
                if (repType.equals("list")) {
                    @SuppressWarnings("unchecked")
                    List<Integer> neighbors = (List<Integer>) ((List<?>) graphData).get(node);
                    for (int nb : neighbors) {
                        if (!visited[nb]) {
                            visited[nb] = true;
                            queue.add(nb);
                        }
                    }
                } else {
                    int[] row = ((int[][]) graphData)[node];
                    for (int i = 0; i < row.length; i++) {
                        if (row[i] != 0 && !visited[i]) {
                            visited[i] = true;
                            queue.add(i);
                        }
                    }
                }
            }
            return visited;
        }
    }

    // -------------------------------
    // DFS worker (Callable<boolean[]>)
    // -------------------------------
    public static class DFSWorker implements Callable<boolean[]> {
        private final Object graphData; // either int[][] or List<List<Integer>>
        private final int start;
        private final String repType;

        public DFSWorker(Object graphData, int start, String repType) {
            this.graphData = graphData;
            this.start = start;
            this.repType = repType;
        }

        @Override
        public boolean[] call() {
            int n = (repType.equals("matrix")) ? ((int[][]) graphData).length : ((List<?>) graphData).size();
            boolean[] visited = new boolean[n];

            if (repType.equals("list")) {
                @SuppressWarnings("unchecked")
                List<List<Integer>> adj = (List<List<Integer>>) graphData;
                dfsList(start, adj, visited);
            } else {
                int[][] mat = (int[][]) graphData;
                dfsMatrix(start, mat, visited);
            }
            return visited;
        }

        private void dfsList(int node, List<List<Integer>> adj, boolean[] visited) {
            visited[node] = true;
            for (int nb : adj.get(node)) {
                if (!visited[nb]) dfsList(nb, adj, visited);
            }
        }

        private void dfsMatrix(int node, int[][] mat, boolean[] visited) {
            visited[node] = true;
            int[] row = mat[node];
            for (int i = 0; i < row.length; i++) {
                if (row[i] != 0 && !visited[i]) dfsMatrix(i, mat, visited);
            }
        }
    }

    // -------------------------------
    // computeReachability: паралельно запускає BFS/DFS від кожної вершини
    // -------------------------------
    public static List<boolean[]> computeReachability(Graph graph, String method, String repType, ExecutorService pool) throws InterruptedException, ExecutionException {
        int n = graph.n;
        Object graphData = repType.equals("matrix") ? graph.adjMatrix : graph.toAdjList();
        List<Callable<boolean[]>> tasks = new ArrayList<>(n);

        for (int i = 0; i < n; i++) {
            if (method.equalsIgnoreCase("BFS")) {
                tasks.add(new BFSWorker(graphData, i, repType));
            } else {
                tasks.add(new DFSWorker(graphData, i, repType));
            }
        }

        List<Future<boolean[]>> futures = pool.invokeAll(tasks);
        List<boolean[]> results = new ArrayList<>(n);
        for (Future<boolean[]> f : futures) {
            results.add(f.get());
        }
        return results;
    }

    // -------------------------------
    // Один експеримент (повторюється iterations раз)
    // -------------------------------
    public static double runExperiment(int n, int density, String method, String repType, int iterations,
                                       AtomicInteger globalProgress, int totalJobs, Random rnd, ExecutorService pool) {
        double totalSeconds = 0.0;
        for (int it = 0; it < iterations; it++) {
            Graph g = generateRandomGraph(n, density, rnd);
            Instant start = Instant.now();
            try {
                computeReachability(g, method, repType, pool);
            } catch (InterruptedException | ExecutionException e) {
                e.printStackTrace();
                // у разі помилки — перериваємо експеримент
                break;
            }
            Instant finish = Instant.now();
            totalSeconds += Duration.between(start, finish).toNanos() / 1e9;
            int done = globalProgress.incrementAndGet();
            // Простий прогрес в консолі (оновлюється кожен виклик)
            printProgress(done, totalJobs);
        }
        return totalSeconds / iterations;
    }

    private static synchronized void printProgress(int done, int total) {
        // Пишемо в одну лінію (перезапис) — підтримка терміналів, що розуміють \r
        double pct = 100.0 * done / total;
        System.out.printf("\rProgress: %d / %d (%.2f%%)", done, total, pct);
        if (done == total) System.out.println(); // кінець — новий рядок
    }

    // -------------------------------
    // Повний набір експериментів
    // -------------------------------
    public static List<Map<String, Object>> runAllExperiments() {
        List<Map<String, Object>> results = new ArrayList<>();

        int[] nodeCounts = {20, 50, 80, 150, 140, 170, 220};
        int[] densities = {15, 25, 60, 75, 95};
        String[] methods = {"BFS", "DFS"};
        String[] representations = {"matrix", "list"};
        int iterations = 300;

        int totalJobs = nodeCounts.length * densities.length * methods.length * representations.length * iterations;

        AtomicInteger globalProgress = new AtomicInteger(0);
        Random rnd = new Random();

        int cpus = Runtime.getRuntime().availableProcessors();
        ExecutorService pool = Executors.newFixedThreadPool(cpus);

        try {
            for (int n : nodeCounts) {
                for (int density : densities) {
                    for (String method : methods) {
                        for (String rep : representations) {
                            double avg = runExperiment(n, density, method, rep, iterations, globalProgress, totalJobs, rnd, pool);
                            Map<String, Object> row = new LinkedHashMap<>();
                            row.put("method", method);
                            row.put("representation", rep);
                            row.put("nodes", n);
                            row.put("density", density);
                            row.put("average_time_sec", avg);
                            results.add(row);
                        }
                    }
                }
            }
        } finally {
            pool.shutdownNow();
        }

        return results;
    }

    // -------------------------------
    // Збереження результатів у TSV
    // -------------------------------
    public static void saveResults(List<Map<String, Object>> results, String filename) {
        if (results == null || results.isEmpty()) return;

        List<String> headers = new ArrayList<>(results.get(0).keySet());
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(filename))) {
            // заголовок
            bw.write(String.join("\t", headers));
            bw.newLine();
            // рядки
            for (Map<String, Object> row : results) {
                List<String> parts = new ArrayList<>();
                for (String h : headers) {
                    Object v = row.get(h);
                    parts.add(v == null ? "" : v.toString());
                }
                bw.write(String.join("\t", parts));
                bw.newLine();
            }
            System.out.println("Results saved to " + filename);
        } catch (IOException e) {
            System.err.println("Error writing results: " + e.getMessage());
        }
    }

    // -------------------------------
    // main
    // -------------------------------
    public static void main(String[] args) {
        System.out.println("Початок експерименту...");
        List<Map<String, Object>> results = runAllExperiments();
        System.out.println("Експерименти завершено. Збереження результатів...");
        saveResults(results, "results.tsv");
        System.out.println("Файл згенеровано");
    }
}
