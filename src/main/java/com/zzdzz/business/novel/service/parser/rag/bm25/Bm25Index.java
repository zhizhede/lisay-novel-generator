package com.zzdzz.business.novel.service.parser.rag.bm25;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * BM25 倒排索引（Okapi BM25 算法实现）。
 *
 * <h2>算法公式</h2>
 * <pre>
 *   score(D, Q) = Σ_{qi ∈ Q} IDF(qi) · (f(qi, D) · (k1 + 1)) / (f(qi, D) + k1 · (1 - b + b · |D| / avgdl))
 *
 *   IDF(qi) = log((N - n(qi) + 0.5) / (n(qi) + 0.5) + 1)
 * </pre>
 * <ul>
 *   <li><b>k1</b> = 1.2（词频饱和参数，常用值；越大则高频词权重越高）</li>
 *   <li><b>b</b> = 0.75（文档长度归一化参数，常用值；0=不归一化 1=完全归一化）</li>
 *   <li><b>N</b> = 总文档数</li>
 *   <li><b>n(qi)</b> = 包含词 qi 的文档数</li>
 *   <li><b>f(qi, D)</b> = 词 qi 在文档 D 中的出现频率</li>
 *   <li><b>|D|</b> = 文档 D 的词项数</li>
 *   <li><b>avgdl</b> = 所有文档的平均词项数</li>
 * </ul>
 *
 * <h2>线程安全</h2>
 * <p>采用 {@link ReentrantReadWriteLock}：查询可并发，写入互斥。
 * 适用于"切章完成后批量索引 + 多线程并行检索"的业务场景。</p>
 *
 * <h2>复杂度</h2>
 * <ul>
 *   <li>索引构建：O(N · L)，N=文档数 L=平均词项数</li>
 *   <li>检索：O(|Q| · avg_posting_length)，Q=query 词项数</li>
 * </ul>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public class Bm25Index {

    /** 词频饱和参数（常用值 1.2） */
    public static final double DEFAULT_K1 = 1.2;

    /** 文档长度归一化参数（常用值 0.75） */
    public static final double DEFAULT_B = 0.75;

    private final double k1;
    private final double b;

    /** 倒排索引：term → PostingList(docId → freqInDoc) */
    private final Map<String, Map<Long, Integer>> invertedIndex = new HashMap<>();

    /** 文档频次：term → 包含该 term 的文档数 */
    private final Map<String, Integer> docFreq = new HashMap<>();

    /** 文档长度：docId → 词项数 */
    private final Map<Long, Integer> docLengths = new HashMap<>();

    /** 平均文档长度（懒重算，仅在 add/remove 时变更） */
    private double avgDocLength = 0.0;

    /** 总文档数 */
    private int totalDocs = 0;

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    /**
     * 使用默认参数（k1=1.2, b=0.75）构造。
     */
    public Bm25Index() {
        this(DEFAULT_K1, DEFAULT_B);
    }

    /**
     * 自定义参数构造（仅供测试 / 调优用）。
     */
    public Bm25Index(double k1, double b) {
        if (k1 < 0) {
            throw new IllegalArgumentException("k1 must be >= 0, got " + k1);
        }
        if (b < 0 || b > 1) {
            throw new IllegalArgumentException("b must be in [0, 1], got " + b);
        }
        this.k1 = k1;
        this.b = b;
    }

    /**
     * 添加一个文档到索引（已存在则覆盖）。
     *
     * @param docId  文档 ID
     * @param tokens 分词结果
     */
    public void addDocument(long docId, List<String> tokens) {
        Objects.requireNonNull(tokens, "tokens must not be null");
        lock.writeLock().lock();
        try {
            // 已存在则先删除（保证幂等）
            if (docLengths.containsKey(docId)) {
                removeDocumentInternal(docId);
            }
            if (tokens.isEmpty()) {
                return;
            }
            // 计算当前文档的 term 频次（避免重复 token 算多次 docFreq）
            Map<String, Integer> termFreqInDoc = new HashMap<>();
            for (String token : tokens) {
                if (token == null || token.isEmpty()) {
                    continue;
                }
                termFreqInDoc.merge(token, 1, Integer::sum);
            }
            // 更新倒排索引
            for (Map.Entry<String, Integer> e : termFreqInDoc.entrySet()) {
                invertedIndex.computeIfAbsent(e.getKey(), k -> new HashMap<>())
                        .put(docId, e.getValue());
            }
            // 更新文档频次
            for (String term : termFreqInDoc.keySet()) {
                docFreq.merge(term, 1, Integer::sum);
            }
            docLengths.put(docId, tokens.size());
            totalDocs = docLengths.size();
            recalcAvgDocLengthInternal();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 从索引中删除一个文档。
     *
     * @param docId 文档 ID
     * @return true=文档存在并已删除 false=文档不在索引中
     */
    public boolean removeDocument(long docId) {
        lock.writeLock().lock();
        try {
            return removeDocumentInternal(docId);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 检索 Top-K 相关文档。
     *
     * @param queryTokens query 分词结果
     * @param topK        返回 Top-K（K &gt; 0）
     * @return 按得分降序的 Top-K 文档列表（空列表表示无匹配）
     */
    public List<Bm25ScoreDoc> search(List<String> queryTokens, int topK) {
        if (queryTokens == null || queryTokens.isEmpty() || topK <= 0) {
            return Collections.emptyList();
        }
        lock.readLock().lock();
        try {
            if (totalDocs == 0 || avgDocLength <= 0) {
                return Collections.emptyList();
            }
            // 聚合每个 query term 在各文档的得分
            Map<Long, Double> scores = new HashMap<>();
            for (String term : queryTokens) {
                if (term == null || term.isEmpty()) {
                    continue;
                }
                Map<Long, Integer> posting = invertedIndex.get(term);
                if (posting == null || posting.isEmpty()) {
                    continue;
                }
                Integer df = docFreq.get(term);
                if (df == null || df == 0) {
                    continue;
                }
                double idf = computeIdf(df);
                for (Map.Entry<Long, Integer> e : posting.entrySet()) {
                    long docId = e.getKey();
                    int freq = e.getValue();
                    Integer docLenObj = docLengths.get(docId);
                    if (docLenObj == null || docLenObj == 0) {
                        continue;
                    }
                    double docLen = docLenObj;
                    double denominator = freq + k1 * (1 - b + b * docLen / avgDocLength);
                    double termScore = (freq * (k1 + 1)) / denominator;
                    scores.merge(docId, idf * termScore, Double::sum);
                }
            }
            if (scores.isEmpty()) {
                return Collections.emptyList();
            }
            // 排序 + Top-K
            List<Bm25ScoreDoc> result = new ArrayList<>(scores.size());
            for (Map.Entry<Long, Double> e : scores.entrySet()) {
                result.add(new Bm25ScoreDoc(e.getKey(), e.getValue()));
            }
            result.sort((a, b) -> Double.compare(b.score(), a.score()));
            if (result.size() > topK) {
                return result.subList(0, topK);
            }
            return result;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 清空索引（用于"删除解析任务"时清理内存里的 BM25 索引）。
     */
    public void clear() {
        lock.writeLock().lock();
        try {
            invertedIndex.clear();
            docFreq.clear();
            docLengths.clear();
            totalDocs = 0;
            avgDocLength = 0.0;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 索引中的文档总数。
     */
    public int size() {
        lock.readLock().lock();
        try {
            return totalDocs;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 索引是否为空。
     */
    public boolean isEmpty() {
        return size() == 0;
    }

    /**
     * 平均文档长度（只读，用于测试 / 调试）。
     */
    public double avgDocLength() {
        lock.readLock().lock();
        try {
            return avgDocLength;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 计算 IDF：{@code log((N - df + 0.5) / (df + 0.5) + 1)}。
     *
     * <p>+1 平滑保证 df=N 时仍为正值（避免得分为负）。
     */
    private double computeIdf(int df) {
        double numerator = totalDocs - df + 0.5;
        double denominator = df + 0.5;
        return Math.log(numerator / denominator + 1.0);
    }

    /**
     * 内部删除（必须已持有写锁）。
     */
    private boolean removeDocumentInternal(long docId) {
        Integer len = docLengths.remove(docId);
        if (len == null) {
            return false;
        }
        // 从倒排索引里清理该 docId 的所有 posting
        Iterator<Map.Entry<String, Map<Long, Integer>>> it = invertedIndex.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Map<Long, Integer>> entry = it.next();
            Map<Long, Integer> posting = entry.getValue();
            if (posting.remove(docId) != null) {
                // 该 term 的 docFreq -1
                Integer newDf = docFreq.merge(entry.getKey(), -1, Integer::sum);
                if (newDf != null && newDf <= 0) {
                    docFreq.remove(entry.getKey());
                }
                if (posting.isEmpty()) {
                    it.remove();
                }
            }
        }
        totalDocs = docLengths.size();
        recalcAvgDocLengthInternal();
        return true;
    }

    /**
     * 内部重算平均文档长度（必须已持有写锁）。
     */
    private void recalcAvgDocLengthInternal() {
        if (docLengths.isEmpty()) {
            avgDocLength = 0.0;
            return;
        }
        long sum = 0;
        for (Integer len : docLengths.values()) {
            sum += len;
        }
        avgDocLength = (double) sum / docLengths.size();
    }
}