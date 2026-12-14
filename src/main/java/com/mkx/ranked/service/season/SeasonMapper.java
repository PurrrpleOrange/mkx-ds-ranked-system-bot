package com.mkx.ranked.service.season;

import com.mkx.ranked.model.dto.SeasonDto;
import com.mkx.ranked.model.SeasonEntity;

public final class SeasonMapper {

    private SeasonMapper() {
    }

    public static SeasonDto toDto(SeasonEntity season) {
        return new SeasonDto(
                season.getId(),
                season.getSeasonNumber(),
                season.getName(),
                season.getStatus(),
                season.getStartDate(),
                season.getPlannedEndDate(),
                season.getEndDate()
        );
    }
}
