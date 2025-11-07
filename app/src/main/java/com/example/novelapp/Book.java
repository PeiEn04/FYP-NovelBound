package com.example.novelapp;

import java.util.List;

/**
 * Book
 * - 只存书本元数据。评分来自 BookReviews，活跃度来自 BookStats。
 */
public class Book {
    private String bookId;
    private String title;
    private String description;
    private String coverUrl;
    private String category;          // 单一分类
    private List<String> tags;        // 最多 4 个
    private String authorUid;

    // 用于筛选/排序的元数据
    private boolean completed;        // true=完结, false=连载
    private long createdAt;           // 发表时间戳（服务器时间）
    private long wordCount;           // 字数累计（写作/发布章节时更新）

    public Book() { }

    public Book(String bookId, String title, String description, String coverUrl,
                String category, List<String> tags, String authorUid) {
        this.bookId = bookId;
        this.title = title;
        this.description = description;
        this.coverUrl = coverUrl;
        this.category = category;
        this.tags = tags;
        this.authorUid = authorUid;
        this.completed = false;
        this.createdAt = System.currentTimeMillis(); // 仅本地构造用；实际上传用 ServerValue.TIMESTAMP
        this.wordCount = 0L;
    }

    // getters / setters
    public String getBookId() { return bookId; }
    public void setBookId(String bookId) { this.bookId = bookId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getCoverUrl() { return coverUrl; }
    public void setCoverUrl(String coverUrl) { this.coverUrl = coverUrl; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public List<String> getTags() { return tags; }
    public void setTags(List<String> tags) { this.tags = tags; }

    public String getAuthorUid() { return authorUid; }
    public void setAuthorUid(String authorUid) { this.authorUid = authorUid; }

    public boolean isCompleted() { return completed; }
    public void setCompleted(boolean completed) { this.completed = completed; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getWordCount() { return wordCount; }
    public void setWordCount(long wordCount) { this.wordCount = wordCount; }
}
