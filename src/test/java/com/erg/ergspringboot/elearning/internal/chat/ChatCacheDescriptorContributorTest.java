package com.erg.ergspringboot.elearning.internal.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.erg.ergspringboot.platform.cache.CacheDescriptor;
import com.erg.ergspringboot.platform.cache.JacksonCacheValueCodec;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class ChatCacheDescriptorContributorTest {

    @Test
    @SuppressWarnings("unchecked")
    void roomPeopleSurviveTheTripThroughRedisAndAreScopedByUser() {
        var mapper = JsonMapper.builder().findAndAddModules().build();
        var descriptor = (CacheDescriptor<Object>) new ChatCacheDescriptorContributor().descriptors(mapper).getFirst();
        var codec = new JacksonCacheValueCodec(mapper);
        List<ChatContact> people = List.of(new ChatContact("u1", "HS Một", "STUDENT", "9A1", "Lớp 9A1"),
                new ChatContact("t1", "Cô Hai", "TEACHER", "9A1", "Lớp 9A1"));

        assertThat(descriptor.name()).isEqualTo(ChatAccessPolicy.ROOM_PEOPLE_CACHE);
        assertThat(codec.decode(descriptor, codec.encode(descriptor, people).bytes())).isEqualTo(people);
        assertThat(descriptor.scopeFor(List.of("tenant", "u1"))).isEqualTo("u1");
    }
}
