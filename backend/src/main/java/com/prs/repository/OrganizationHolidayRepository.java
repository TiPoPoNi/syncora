package com.prs.repository;

import com.prs.entity.OrganizationHoliday;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface OrganizationHolidayRepository extends JpaRepository<OrganizationHoliday, Long> {
    List<OrganizationHoliday> findByOrganizationIdOrderByHolidayDateAsc(Long organizationId);
    boolean existsByOrganizationIdAndHolidayDate(Long organizationId, LocalDate holidayDate);
}
