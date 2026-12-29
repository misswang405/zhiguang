package com.tongji.knowpost;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.tongji.cache.hotkey.HotKeyDetector;
import com.tongji.common.exception.BusinessException;
import com.tongji.counter.service.CounterService;
import com.tongji.knowpost.mapper.KnowPostMapper;
import com.tongji.knowpost.model.KnowPost;
import com.tongji.knowpost.model.KnowPostFeedRow;
import com.tongji.knowpost.model.PostCategory;
import com.tongji.knowpost.service.impl.KnowPostFeedServiceImpl;
import com.tongji.knowpost.service.impl.KnowPostServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PostCategoryTest {
    private final KnowPostMapper mapper = mock(KnowPostMapper.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class, RETURNS_DEEP_STUBS);
    private final KnowPostFeedServiceImpl feed = new KnowPostFeedServiceImpl(mapper, redis, new ObjectMapper(),
            mock(CounterService.class), Caffeine.newBuilder().build(), Caffeine.newBuilder().build(), mock(HotKeyDetector.class));

    @Test
    void categoriesAreUniqueAndExcludeRecommendation() {
        assertEquals(12, PostCategory.ALL.stream().map(PostCategory::id).distinct().count());
        assertTrue(PostCategory.ALL.stream().noneMatch(c -> c.name().equals("推荐") || c.suggestions().isEmpty()));
        assertFalse(PostCategory.contains(null));
        assertThrows(BusinessException.class, () -> feed.getPublicFeed(1, 30, null, 99L));
        verifyNoInteractions(mapper);
    }

    @Test
    void publishRequiresValidCategoryAndOwnedDraft() {
        var service = new KnowPostServiceImpl(mapper, null, new ObjectMapper(), null, null, null, redis,
                Caffeine.newBuilder().build(), null, null, null, feed);
        var draft = KnowPost.builder().creatorId(1L).status("draft").build();
        when(mapper.findById(2L)).thenReturn(draft);
        assertThrows(BusinessException.class, () -> service.publish(1, 2));
        draft.setTagId(99L);
        assertThrows(BusinessException.class, () -> service.publish(1, 2));
        draft.setTagId(4L);
        assertThrows(BusinessException.class, () -> service.publish(3, 2));
        verify(mapper, never()).publish(anyLong(), anyLong());
    }

    @Test
    void publicQueryFiltersByCategoryBeforePagination() throws java.io.IOException {
        var config = new org.apache.ibatis.session.Configuration();
        String resource = "mapper/KnowPostMapper.xml";
        try (var stream = org.apache.ibatis.io.Resources.getResourceAsStream(resource)) {
            new org.apache.ibatis.builder.xml.XMLMapperBuilder(stream, config, resource, config.getSqlFragments()).parse();
        }
        var query = config.getMappedStatement(KnowPostMapper.class.getName() + ".listFeedPublic");
        var args = new java.util.HashMap<String, Object>();
        args.put("limit", 31);
        args.put("offset", 0);
        String all = query.getBoundSql(args).getSql();
        assertTrue(all.contains("p.status = 'published' AND p.visible = 'public'"));
        assertFalse(all.contains("AND p.tag_id ="));
        args.put("tagId", 4L);
        String filtered = query.getBoundSql(args).getSql();
        assertTrue(filtered.contains("AND p.tag_id = ?"));
        assertTrue(filtered.indexOf("AND p.tag_id") < filtered.indexOf("LIMIT"));
        assertTrue(filtered.contains("ORDER BY p.publish_time DESC, p.id DESC"));
    }

    @Test
    void filteringPrecedesPagingAndCachesAreIsolated() {
        var row = new KnowPostFeedRow();
        row.setId(101L);
        row.setTagId(4L);
        row.setTags("[\"编程\"]");
        row.setImgUrls("[\"first\",\"second\"]");
        when(mapper.listFeedPublic(4L, 2, 1)).thenReturn(List.of(row, row));
        when(redis.opsForValue().get(anyString())).thenReturn(null);
        var page = feed.getPublicFeed(2, 1, null, 4L);
        assertTrue(page.hasMore());
        assertEquals(1, page.items().size());
        assertEquals(4L, page.items().getFirst().tagId());
        assertEquals("first", page.items().getFirst().coverImage());
        assertTrue(feed.getPublicFeed(2, 1, null, 1L).items().isEmpty());
        assertTrue(feed.getPublicFeed(2, 1, null, null).items().isEmpty());
        feed.getPublicFeed(2, 1, null, 1L);
        verify(mapper).listFeedPublic(1L, 2, 1);
        feed.invalidatePublicFeed();
        feed.getPublicFeed(2, 1, null, 1L);
        verify(mapper, times(2)).listFeedPublic(1L, 2, 1);
        verify(redis.opsForValue()).increment("feed:public:revision");
    }
}
