package com.jobpilot.repository;
import com.jobpilot.entity.SavedAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface SavedAnswerRepository extends JpaRepository<SavedAnswer,Long>{
 List<SavedAnswer> findAllByOrderByUpdatedAtDesc();
}
