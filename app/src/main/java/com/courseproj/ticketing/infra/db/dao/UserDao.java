package com.courseproj.ticketing.infra.db.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;
import com.courseproj.ticketing.infra.db.entity.UserEntity;

/**
 * Room DAO for privacy-minimized user accounts and role profiles.
 */
@Dao
public interface UserDao {
  @Insert(onConflict = OnConflictStrategy.ABORT)
  void insert(UserEntity entity);

  @Update
  void update(UserEntity entity);

  @Query("SELECT * FROM users WHERE user_id = :userId LIMIT 1")
  UserEntity findById(String userId);

  @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
  UserEntity findByUsername(String username);
}
