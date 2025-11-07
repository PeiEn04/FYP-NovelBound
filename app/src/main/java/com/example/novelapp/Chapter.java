package com.example.novelapp;

import com.google.firebase.database.ServerValue;

public class Chapter {

    private String chapterId;
    private String topic;
    private String content;
    private String status;
    private Object timestamp;
    private Long orderIndex; // ★ 已有

    // ★ 新增：字数字段
    private Integer wordCount;

    // ★ 已有：作者寄语（仅 pinned 时展示）
    private String authorNote;
    private Boolean authorNotePinned;

    public Chapter() {}

    public Chapter(String chapterId, String topic, String content, String status) {
        this.chapterId = chapterId;
        this.topic = topic;
        this.content = content;
        this.status = status;
        this.timestamp = ServerValue.TIMESTAMP;
    }

    // ---------- Getters ----------
    public String getChapterId() { return chapterId; }
    public String getTopic() { return topic; }
    public String getContent() { return content; }
    public String getStatus() { return status; }
    public Object getTimestamp() { return timestamp; }
    public Long getOrderIndex() { return orderIndex == null ? 0L : orderIndex; }

    public String getAuthorNote() { return authorNote; }
    public Boolean getAuthorNotePinned() { return authorNotePinned == null ? Boolean.FALSE : authorNotePinned; }

    // ★ 新增 Getter：字数
    public Integer getWordCount() {
        // 如果为空则返回 0，避免 NullPointerException
        return wordCount == null ? 0 : wordCount;
    }

    // ---------- Setters ----------
    public void setChapterId(String chapterId) { this.chapterId = chapterId; }
    public void setTopic(String topic) { this.topic = topic; }
    public void setContent(String content) { this.content = content; }
    public void setStatus(String status) { this.status = status; }
    public void setTimestamp(Object timestamp) { this.timestamp = timestamp; }
    public void setOrderIndex(Long orderIndex) { this.orderIndex = orderIndex; }

    public void setAuthorNote(String authorNote) { this.authorNote = authorNote; }
    public void setAuthorNotePinned(Boolean authorNotePinned) { this.authorNotePinned = authorNotePinned; }

    // ★ 新增 Setter：字数
    public void setWordCount(Integer wordCount) {
        this.wordCount = wordCount;
    }
}
