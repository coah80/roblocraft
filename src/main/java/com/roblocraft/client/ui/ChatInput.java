package com.roblocraft.client.ui;

import com.roblocraft.client.roblox.RobloxNames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import java.util.*;
import java.util.regex.*;

/** The 2016 chat bar's slash commands, message modes and block/mute lists (Modules/Chat.lua CreateChatBarWidget and CreateChat). */
public final class ChatInput {
    public enum Mode{ALL,TEAM,WHISPER}
    public static Mode mode=Mode.ALL;
    /** Whisper recipient, shown as {@code [name]} in the bar. */
    public static String target="";
    /** The bar text, which outlives focus: only Escape and a successful send clear it (Chat.lua ClearTextOnFocus=false). */
    public static String draft="";
    /** SetMessageMode has run once: from then on the bar text starts 7 px after the mode label, even back in All mode (Chat.lua:1221-1225). Lasts the session. */
    public static boolean indented;
    /** Chat.lua FLOOD_CHECK_MESSAGE_COUNT / FLOOD_CHECK_MESSAGE_INTERVAL: send times of the last 15 s. */
    private static final ArrayList<Long> SENT=new ArrayList<>();
    private static final int FLOOD_COUNT=7;
    private static final long FLOOD_INTERVAL=15_000_000_000L;
    /** Lower-case display names; blocked and muted players disappear from the history and from bubble chat. */
    private static final Set<String> BLOCKED=new HashSet<>(),MUTED=new HashSet<>();
    private enum Action{WHISPER,TEAM,ALL,EMOTE,HELP,BLOCK,UNBLOCK,MUTE,UNMUTE}
    private static final String NAME="([A-Za-z0-9]+_?[A-Za-z0-9]+)";
    /** Chat.lua ChatMatchingRegex, in table order. {@code /e} keeps its text for the emote hook; the rest are consumed here. */
    private static final Map<Pattern,Action> COMMANDS=new LinkedHashMap<>();
    static{
        int i=Pattern.CASE_INSENSITIVE;
        COMMANDS.put(Pattern.compile("^/w "+NAME,i),Action.WHISPER);COMMANDS.put(Pattern.compile("^/whisper "+NAME,i),Action.WHISPER);
        COMMANDS.put(Pattern.compile("^%"),Action.TEAM);COMMANDS.put(Pattern.compile("^\\(TEAM\\)"),Action.TEAM);COMMANDS.put(Pattern.compile("^/t",i),Action.TEAM);COMMANDS.put(Pattern.compile("^/team",i),Action.TEAM);
        COMMANDS.put(Pattern.compile("^/a",i),Action.ALL);COMMANDS.put(Pattern.compile("^/all",i),Action.ALL);COMMANDS.put(Pattern.compile("^/s",i),Action.ALL);COMMANDS.put(Pattern.compile("^/say",i),Action.ALL);
        COMMANDS.put(Pattern.compile("^/e",i),Action.EMOTE);COMMANDS.put(Pattern.compile("^/emote",i),Action.EMOTE);
        COMMANDS.put(Pattern.compile("^/\\?"),Action.HELP);COMMANDS.put(Pattern.compile("^/help",i),Action.HELP);
        COMMANDS.put(Pattern.compile("^/block "+NAME,i),Action.BLOCK);COMMANDS.put(Pattern.compile("^/unblock "+NAME,i),Action.UNBLOCK);COMMANDS.put(Pattern.compile("^/mute "+NAME,i),Action.MUTE);COMMANDS.put(Pattern.compile("^/unmute "+NAME,i),Action.UNMUTE);
    }
    /** Result of {@link #process}: the bar text after any command was eaten, and whether the whole line was a command that must not be sent. */
    public record Processed(String text,boolean consumed){}

    public static boolean hidden(String name){var key=name.toLowerCase(Locale.ROOT);return BLOCKED.contains(key)||MUTED.contains(key);}
    public static void clear(){mode=Mode.ALL;target="";indented=false;draft="";SENT.clear();BLOCKED.clear();MUTED.clear();}
    /** SetMessageMode: the first time the label text actually changes the bar text gets its permanent indent. */
    public static void setMode(Mode next,String recipient){String before=modeLabel();mode=next;if(next==Mode.WHISPER)target=recipient;if(!modeLabel().equals(before))indented=true;}
    /** A clicked name (SelectPlayerEvent): whisper that player. */
    public static void whisper(String name){setMode(Mode.WHISPER,name);}
    /** Chat.lua SanitizeInput: its pattern {@code ^%s*(.*)%s*$} only drops the leading whitespace, because the greedy capture keeps the rest. */
    public static String sanitize(String text){return text.stripLeading();}
    public static PlayerInfo find(String name){var connection=Minecraft.getInstance().getConnection();if(connection==null)return null;for(var info:connection.getOnlinePlayers())if(info.getProfile().getName().equalsIgnoreCase(name)||RobloxNames.name(info.getProfile().getId(),info.getProfile().getName()).equalsIgnoreCase(name))return info;return null;}
    private static String shown(PlayerInfo info){return RobloxNames.name(info.getProfile().getId(),info.getProfile().getName());}
    /** The text shown in the bar's mode label ({@code [Team]}, {@code [Name]}), empty for All. */
    public static String modeLabel(){return switch(mode){case TEAM->"[Team]";case WHISPER->"["+target+"]";default->"";};}
    public static int modeColor(){return mode==Mode.TEAM?0xE6CF00:0x4D8BFF;}

    /**
     * ProcessChatBarModes. While typing ({@code enter=false}) a command only counts once whitespace follows it; on Enter it may also be the whole line.
     * Chat modes strip their command and switch the bar, the other commands run and are consumed.
     */
    public static Processed process(String raw,boolean enter){
        String original=sanitize(raw),text=raw;boolean consumed=false;
        for(var entry:COMMANDS.entrySet()){
            Matcher m=entry.getKey().matcher(original);if(!m.find())continue;
            int finish=m.end();boolean space=finish<original.length()&&Character.isWhitespace(original.charAt(finish));
            if(!((enter&&finish==original.length())||space))continue;
            String capture=m.groupCount()>0?m.group(1):null;String rest=original.substring(Math.min(original.length(),finish+1));
            switch(entry.getValue()){
                case WHISPER->{var found=capture==null?null:find(capture);if(found!=null){setMode(Mode.WHISPER,shown(found));text=rest;}else if(enter){text="";CoreGui.system("Unable to Send a Whisper to Player: "+(capture==null?"Unknown":capture));consumed=true;}}
                case TEAM->{setMode(Mode.TEAM,target);text=rest;}
                case ALL->{setMode(Mode.ALL,target);text=rest;}
                case EMOTE->setMode(Mode.ALL,target);
                default->{if(enter){command(entry.getValue(),capture);text="";consumed=true;}}
            }
        }
        return new Processed(text,consumed);
    }

    private static void command(Action action,String capture){
        var found=capture==null?null:find(capture);String name=capture==null?"":capture;
        switch(action){
            case HELP->help();
            case BLOCK->{if(found==null)CoreGui.system("Cannot block "+name+" because they are not in the game.");else restrict(BLOCKED,found,"is now blocked.","is already blocked.","You cannot block yourself.");}
            case UNBLOCK->{if(found==null)CoreGui.system("Cannot unblock "+name+" because they are not in the game.");else release(BLOCKED,found,"is no longer blocked.","is not blocked.");}
            case MUTE->{if(found==null)CoreGui.system("Cannot mute "+name+" because they are not in the game.");else restrict(MUTED,found,"is now muted.","is already muted.","You cannot mute yourself.");}
            case UNMUTE->{if(found==null)CoreGui.system("Cannot unmute "+name+" because they are not in the game.");else release(MUTED,found,"is no longer muted.","is not muted.");}
            default->{}
        }
    }
    private static void restrict(Set<String> list,PlayerInfo info,String done,String already,String self){var mc=Minecraft.getInstance();String name=shown(info);if(mc.player!=null&&info.getProfile().getId().equals(mc.player.getUUID())){CoreGui.system(self);return;}if(list.add(name.toLowerCase(Locale.ROOT)))CoreGui.system(name+" "+done);else CoreGui.system(name+" "+already);}
    private static void release(Set<String> list,PlayerInfo info,String done,String not){String name=shown(info);if(list.remove(name.toLowerCase(Locale.ROOT)))CoreGui.system(name+" "+done);else CoreGui.system(name+" "+not);}
    /** Chat:PrintHelp. */
    public static void help(){
        CoreGui.system("Help Menu");CoreGui.system("Chat Commands:");
        CoreGui.system("/w [PlayerName] or /whisper [PlayerName] - Whisper Chat");CoreGui.system("/t or /team - Team Chat");CoreGui.system("/a or /all - All Chat");
        CoreGui.system("/block [PlayerName] - Block communications from Target Player");CoreGui.system("/unblock [PlayerName] - Restore communications with Target Player");
        CoreGui.system("/mute [PlayerName] - Mute in-game communications from Target Player");CoreGui.system("/unmute [PlayerName] - Restore in-game communications with Target Player");
    }

    /**
     * OnChatBarFocusLost with Enter: run any command, then send what is left in the current message mode. Returns the text the bar keeps:
     * "" after a send or a consumed command, otherwise what is left of the line (an empty or flooded send leaves it in the bar).
     */
    public static String submit(String raw){
        String routed=com.roblocraft.luau.client.ClientHost.routeChat(raw);
        if(routed!=null)return routed;
        var mc=Minecraft.getInstance();if(mc.player==null)return raw;
        if(sanitize(raw).startsWith("/")&&com.roblocraft.client.avatar.AvatarClient.emoteCommand(sanitize(raw).substring(1)))return "";
        var processed=process(raw,true);String left=processed.text(),text=sanitize(left);
        if(processed.consumed())return "";
        if(text.isEmpty())return left;
        long now=System.nanoTime();SENT.removeIf(t->now-t>FLOOD_INTERVAL);
        if(SENT.size()>FLOOD_COUNT){CoreGui.system("Wait before sending another message.");return left;}
        switch(mode){
            case TEAM->{if(mc.player.getTeam()==null)CoreGui.system("You're not on a team.");else mc.player.connection.sendCommand("teammsg "+text);}
            case WHISPER->{var info=find(target);if(info==null)CoreGui.system("Invalid whisper target.");else if(info.getProfile().getId().equals(mc.player.getUUID()))CoreGui.system("You cannot send a whisper to yourself.");else mc.player.connection.sendCommand("msg "+info.getProfile().getName()+" "+text);}
            default->{if(text.startsWith("/"))mc.player.connection.sendCommand(text.substring(1));else mc.player.connection.sendChat(text);}
        }
        SENT.add(now);return "";
    }
}
