package fr.maxlego08.zauctionhouse.api.configuration;

import fr.maxlego08.zauctionhouse.api.configuration.records.ExpirationConfiguration;
import fr.maxlego08.zauctionhouse.api.configuration.records.NumberMultiplicationConfiguration;

public interface Configuration {
    ExpirationConfiguration getSellExpiration();

    NumberMultiplicationConfiguration getNumberMultiplicationConfiguration();
}
