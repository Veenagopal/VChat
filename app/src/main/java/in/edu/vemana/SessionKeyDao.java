package in.edu.vemana;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface SessionKeyDao {

    // Symmetric lookup (either order)
    @Query("SELECT * FROM session_keys WHERE " +
            "(sender = :p1 AND receiver = :p2) OR (sender = :p2 AND receiver = :p1) " +
            "LIMIT 1")
    SessionKeyEntity getSessionKey(String p1, String p2);

    // Fail loudly if duplicate — we’ll delete then insert (see helper below)
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insert(SessionKeyEntity key);

    // Delete exactly this ordered pair
    @Query("DELETE FROM session_keys WHERE sender = :sender AND receiver = :receiver")
    void delete(String sender, String receiver);

    // NEW: delete both orders (use this before insert)
    @Query("DELETE FROM session_keys WHERE (sender = :p1 AND receiver = :p2) OR (sender = :p2 AND receiver = :p1)")
    void deletePairSymmetric(String p1, String p2);

    // NEW: read all (optional cleanup/diagnostics)
    @Query("SELECT * FROM session_keys")
    List<SessionKeyEntity> getAll();

    @Query("DELETE FROM session_keys")
    void deleteAll();
    // SessionKeyDao.java (add these)
    @Query("UPDATE session_keys SET sender_key = :sKey, receiver_key = :rKey WHERE id = :id")
    void updateKeys(long id, String sKey, String rKey);
    @Query("SELECT * FROM session_keys WHERE sender = :me OR receiver = :me")
    java.util.List<SessionKeyEntity> getAllForUser(String me);

}
