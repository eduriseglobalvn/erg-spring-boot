package com.erg.ergspringboot.platform.redis;

import io.lettuce.core.RedisCredentials;
import io.lettuce.core.RedisCredentialsProvider;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.api.StatefulConnection;
import org.apache.commons.pool2.impl.GenericObjectPoolConfig;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettucePoolingClientConfiguration;

final class RedisClientFactory {

    private RedisClientFactory() {
    }

    static LettuceConnectionFactory create(ErgRedisProperties.Endpoint properties) {
        RedisURI uri = RedisURI.create(properties.getUrl());
        RedisStandaloneConfiguration server = new RedisStandaloneConfiguration(uri.getHost(), uri.getPort());
        server.setDatabase(uri.getDatabase());
        // Lettuce 7 no longer exposes the URL's user and password as getters, only through its credentials provider
        // (a static one for a URL, so resolving it does not block on anything).
        RedisCredentialsProvider provider = uri.getCredentialsProvider();
        RedisCredentials credentials = provider == null ? null : provider.resolveCredentials().block();
        if (credentials != null && credentials.hasUsername() && !credentials.getUsername().isBlank()) {
            server.setUsername(credentials.getUsername());
        }
        if (credentials != null && credentials.hasPassword() && credentials.getPassword().length > 0) {
            server.setPassword(RedisPassword.of(credentials.getPassword()));
        }

        GenericObjectPoolConfig<StatefulConnection<?, ?>> pool = new GenericObjectPoolConfig<>();
        pool.setMaxTotal(properties.getPoolSize());
        pool.setMaxIdle(properties.getPoolSize());
        pool.setMinIdle(Math.min(properties.getMinIdle(), properties.getPoolSize()));
        pool.setMaxWait(properties.getConnectTimeout());
        pool.setTestOnBorrow(true);

        LettucePoolingClientConfiguration.LettucePoolingClientConfigurationBuilder builder =
                LettucePoolingClientConfiguration.builder()
                        .poolConfig(pool)
                        .commandTimeout(properties.getCommandTimeout())
                        .clientOptions(io.lettuce.core.ClientOptions.builder()
                                .autoReconnect(true)
                                // fail fast during a Redis outage instead of queueing commands
                                .disconnectedBehavior(io.lettuce.core.ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                                .socketOptions(SocketOptions.builder()
                                        .connectTimeout(properties.getConnectTimeout())
                                        .build())
                                .build())
                        .shutdownTimeout(properties.getConnectTimeout());
        if (uri.isSsl()) {
            builder.useSsl();
        }

        LettuceConnectionFactory factory = new LettuceConnectionFactory(server, builder.build());
        factory.setShareNativeConnection(true);
        return factory;
    }
}
