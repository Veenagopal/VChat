package in.edu.vemana;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface MessageDao {
    @Insert
    void insertMessage(MessageEntity message);

    @Query("SELECT * FROM messages WHERE (sender = :user1 AND receiver = :user2) OR (sender = :user2 AND receiver = :user1) ORDER BY timestamp ASC")
    List<MessageEntity> getMessagesBetween(String user1, String user2);

    @Query("SELECT DISTINCT  CASE   WHEN sender = :currentUserPhone THEN receiver  ELSE sender END AS contact  FROM messages  WHERE sender = :currentUserPhone OR receiver = :currentUserPhone")
    List<String> getDistinctSenders(String currentUserPhone);
    @Query("SELECT DISTINCT receiver FROM messages WHERE sender = :currentUserPhone")
    List<String> getDistinctReceivers(String currentUserPhone);
    // Return all messages where `sender` == given phone (you used this name earlier)
    @Query("SELECT * FROM messages WHERE sender = :senderPhone ORDER BY timestamp ASC")
    List<MessageEntity> getMessagesFromSender(String senderPhone);
    @Query(" SELECT DISTINCT CASE WHEN sender = :currentUserPhone THEN receiver ELSE sender END AS contact FROM messages WHERE sender = :currentUserPhone OR receiver = :currentUserPhone" )
    List<String> getDistinctChatPartners(String currentUserPhone);



    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE sender = :sender AND receiver = :receiver AND timestamp = :ts AND message = :msg)")
    boolean existsMessage(String sender, String receiver, long ts, String msg);

}
