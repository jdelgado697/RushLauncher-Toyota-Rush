package cl.rush.launcher;

import java.util.UUID;

/** A phone can submit one expiring proposal; it never controls the active route. */
final class RushConnectInbox {
    static final long TTL_MS=600000L;
    static final class Item{
        final String id=UUID.randomUUID().toString();
        final RushConnectDestination destination;
        final long at;
        Item(RushConnectDestination d,long time){destination=d;at=time;}
    }
    private Item pending;
    synchronized Item peek(long now){if(pending!=null&&(now<pending.at||now-pending.at>=TTL_MS))pending=null;return pending;}
    synchronized Item offer(RushConnectDestination d,long now){
        if(d==null||d.shortUrl!=null||peek(now)!=null)return null;
        return pending=new Item(d,now);
    }
    synchronized Item take(String id,long now){
        Item item=peek(now);if(item==null||!item.id.equals(id))return null;pending=null;return item;
    }
    synchronized void clear(){pending=null;}
}