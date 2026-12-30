package com.erg.ergspringboot.elearning.internal.chat;

import com.erg.ergspringboot.platform.cache.CacheDescriptor;
import com.erg.ergspringboot.platform.cache.CacheDescriptorContributor;
import java.time.Duration;
import java.util.List;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * The people of a user's classes, key {tenantId, userId}, scoped by user. It only decides which class rooms a chat list shows,
 * so a class change may take ten minutes to move the room; access checks never read it ({@link ChatAccessPolicy#roomPeople}).
 */
@Component
class ChatCacheDescriptorContributor implements CacheDescriptorContributor {
    @Override
    public List<CacheDescriptor<?>> descriptors(ObjectMapper mapper) {
        return List.of(new CacheDescriptor<>(ChatAccessPolicy.ROOM_PEOPLE_CACHE,
                mapper.getTypeFactory().constructCollectionType(List.class, ChatContact.class), Duration.ofMinutes(10),
                Duration.ofMinutes(30), 32L * 1024 * 1024, 512 * 1024, true, false,
                key -> key instanceof List<?> parts && parts.size() > 1 ? String.valueOf(parts.get(1)) : null));
    }
}
