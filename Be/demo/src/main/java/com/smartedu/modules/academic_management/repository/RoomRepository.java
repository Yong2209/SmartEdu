package com.smartedu.modules.academic_management.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.smartedu.modules.academic_management.entity.Room;

public interface RoomRepository extends JpaRepository<Room, Long> {
    List<Room> findAllByOrderByRoomCodeAsc();
    Optional<Room> findByRoomCodeIgnoreCase(String roomCode);
}
