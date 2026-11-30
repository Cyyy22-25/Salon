package com.beautethatlasts.salon.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.beautethatlasts.salon.model.Appointment;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    @EntityGraph(attributePaths = "customer")
    List<Appointment> findAllByOrderByAppointmentDateAscAppointmentTimeAsc();

    @EntityGraph(attributePaths = "customer")
    Optional<Appointment> findByReference(String reference);
}
