package ru.moonlightproject.dev.selene.velocity;

import java.util.*;
import ru.moonlightproject.dev.selene.core.MaintenanceMessage;

final class WhitelistRegistry {
 private record Snapshot(long revision,Set<String> names){}
 private final Map<String,Snapshot> servers=new HashMap<>();
 /** Names added on the proxy (/maintenance whitelist); they count on every node. */
 private Set<String> proxy=Set.of();
 synchronized void replaceProxy(Collection<String> names){Set<String> next=new TreeSet<>();for(String n:names)next.add(n.toLowerCase(Locale.ROOT));proxy=Set.copyOf(next);}
 synchronized Set<String> proxyNames(){return proxy;}
 synchronized boolean replace(String serverId,long revision,List<MaintenanceMessage.Entry> entries){
  Snapshot current=servers.get(serverId);if(current!=null&&revision<=current.revision())return false;
  Set<String> names=new HashSet<>();for(var entry:entries)names.add(entry.name().toLowerCase(Locale.ROOT));
  servers.put(serverId,new Snapshot(revision,Set.copyOf(names)));return true;
 }
 synchronized void remove(String serverId){servers.remove(serverId);}
 synchronized boolean contains(String username){if(username==null)return false;String key=username.toLowerCase(Locale.ROOT);return proxy.contains(key)||servers.values().stream().anyMatch(s->s.names().contains(key));}
 synchronized int unionSize(){Set<String> union=new HashSet<>(proxy);servers.values().forEach(s->union.addAll(s.names()));return union.size();}
 synchronized Set<String> union(){Set<String> union=new TreeSet<>(proxy);servers.values().forEach(s->union.addAll(s.names()));return union;}
 synchronized int serverCount(){return servers.size();}
}
