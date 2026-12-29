package com.tongji.knowpost.service;

import com.tongji.knowpost.api.dto.FeedPageResponse;

/**
 * 知文 Feed 业务接口。
 */
public interface KnowPostFeedService {
    FeedPageResponse getPublicFeed(int page, int size, Long currentUserIdNullable, Long tagId);

    void invalidatePublicFeed();

    FeedPageResponse getMyPublished(long userId, int page, int size);

    /** 清除指定作者的发布列表缓存。 */
    void invalidateUserFeed(long userId);
}