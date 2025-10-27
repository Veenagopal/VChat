    package in.edu.vemana;

    import android.util.Log;

    import androidx.annotation.NonNull;
    import androidx.room.ColumnInfo;
    import androidx.room.Entity;
    import androidx.room.PrimaryKey;

    @Entity(tableName = "session_keys")
    public class SessionKeyEntity {
        @PrimaryKey(autoGenerate = true)
        public int id;

        @ColumnInfo(name = "sender")
        public String sender;

        @ColumnInfo(name = "sender_key")
        public String senderKey;  // encrypted for sender

        @ColumnInfo(name = "receiver")
        public String receiver;

        @ColumnInfo(name = "receiver_key")
        public String receiverKey;  // encrypted for receiver

        @ColumnInfo(name = "timestamp")
        public long timestamp;

        // Constructor
        public SessionKeyEntity(String sender, String senderKey, String receiver, String receiverKey, long timestamp) {
            this.sender = sender;
            this.senderKey = senderKey;
            this.receiver = receiver;
            this.receiverKey = receiverKey;
            this.timestamp = timestamp;
        }

        @NonNull
        @Override
        public String toString() {
            String s = "sender"+this.sender+", senderkey="+this.senderKey+", receiver= "+this.receiver+", receiver key="+this.receiverKey;
            return s;

        }
    }
