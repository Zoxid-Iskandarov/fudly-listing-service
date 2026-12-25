package com.fudly.listing.listing.infrastructure.scheduling;

import com.fudly.listing.listing.application.ListingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ListingExpirationSchedulerTest {

    @Mock
    private ListingService listingService;

    private ListingExpirationScheduler listingExpirationScheduler;

    @BeforeEach
    void setUp() {
        listingExpirationScheduler = new ListingExpirationScheduler(listingService);
    }

    @Test
    void expireOutdatedListings_whenCalled_shouldDelegateToService() {
        // Arrange
        doReturn(2).when(listingService).expireOutdatedListings();

        // Act
        listingExpirationScheduler.expireOutdatedListings();

        // Assert
        verify(listingService).expireOutdatedListings();
    }
}
