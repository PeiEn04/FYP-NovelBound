package com.example.novelapp;

import java.util.HashMap;
import java.util.Map;

public class Review {
    private String userId;
    private String userName;
    private String content;
    private float rating;
    private long timestamp;
    private String userAvatar; // ✅ 新增：头像 URL

    private int likeCount; // ✅ 点赞数量
    private Map<String, Boolean> likes; // ✅ 记录点赞的用户ID

    // ⚙️ 必须要有空构造函数供 Firebase 反序列化
    public Review() {}

    // ✅ 新构造函数（包含头像URL）
    public Review(String userId, String userName, String content, float rating, long timestamp, String userAvatar) {
        this.userId = userId;
        this.userName = userName;
        this.content = content;
        this.rating = rating;
        this.timestamp = timestamp;
        this.userAvatar = userAvatar;
        this.likeCount = 0;
        this.likes = new HashMap<>();
    }

    // ✅ Getter & Setter
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getUserName() { return userName; }
    public void setUserName(String userName) { this.userName = userName; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public float getRating() { return rating; }
    public void setRating(float rating) { this.rating = rating; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public String getUserAvatar() { return userAvatar; }
    public void setUserAvatar(String userAvatar) { this.userAvatar = userAvatar; }

    public int getLikeCount() { return likeCount; }
    public void setLikeCount(int likeCount) { this.likeCount = likeCount; }

    public Map<String, Boolean> getLikes() { return likes; }
    public void setLikes(Map<String, Boolean> likes) { this.likes = likes; }
}
