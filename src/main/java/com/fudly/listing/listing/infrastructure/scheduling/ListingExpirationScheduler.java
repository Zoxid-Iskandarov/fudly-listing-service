package com.fudly.listing.listing.infrastructure.scheduling;

import com.fudly.listing.listing.application.ListingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class ListingExpirationScheduler {

    private final ListingService listingService;

    @Scheduled(fixedDelayString = "${app.listing.expiration.scan-interval}", timeUnit = TimeUnit.MINUTES)
    public void expireOutdatedListings() {
        int expiredCount = listingService.expireOutdatedListings();
        if (expiredCount > 0) {
            log.info("Expired {} outdated listings", expiredCount);
        }
    }
}
