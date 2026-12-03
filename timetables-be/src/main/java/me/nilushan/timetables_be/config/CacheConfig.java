package me.nilushan.timetables_be.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@Configuration
@Profile("!worker")
@EnableCaching
public class CacheConfig {

    public static final String CACHE_ZONAL_DASHBOARD = "zonalDashboard";
    public static final String CACHE_ZONAL_SCHOOLS = "zonalSchools";
    public static final String CACHE_ZONAL_SCHOOL_DETAIL = "zonalSchoolDetail";
    public static final String CACHE_ZONAL_COMPARE = "zonalCompare";

    @Bean
    public CacheManager cacheManager() {
        return new ConcurrentMapCacheManager(
                CACHE_ZONAL_DASHBOARD,
                CACHE_ZONAL_SCHOOLS,
                CACHE_ZONAL_SCHOOL_DETAIL,
                CACHE_ZONAL_COMPARE
        );
    }

    /**
     * Periodically expires cached zonal reporting aggregates so dashboard reads stay within a 5-minute freshness window.
     */
    @Scheduled(fixedDelay = 300_000)
    public void evictZonalCaches() {
        CacheManager manager = cacheManager();
        for (String name : manager.getCacheNames()) {
            Cache cache = manager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        }
        log.debug("Cleared zonal reporting dashboard caches");
    }
}
