package com.roblocraft.client.ui.modern;

import com.roblocraft.client.ui.GuiText;
import java.util.*;
import java.util.regex.*;

public final class ChatRichText {
    private ChatRichText(){}
    public record Span(String text,int size,int weight,boolean italic,int color,double alpha,boolean underline,boolean strike,int strokeColor,int strokeSize,double strokeAlpha,int markColor,double markAlpha){}
    private static final Pattern TAG=Pattern.compile("([A-Za-z][A-Za-z0-9_-]*)((?:\\s+[A-Za-z][A-Za-z0-9_-]*\\s*=\\s*(?:\"[^\"]*\"|'[^']*'))*)\\s*(/?)");
    private static final Pattern ATTR=Pattern.compile("([A-Za-z][A-Za-z0-9_-]*)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
    private static final Map<String,Integer> WEIGHTS=Map.of("thin",100,"extralight",200,"light",300,"regular",400,"medium",500,"semibold",600,"bold",700,"extrabold",800,"heavy",900,"black",900);
    private record Frame(String name,State previous){}
    private static final class State implements Cloneable{
        int size,weight,color,strokeColor,strokeSize=-1,markColor;
        boolean italic,underline,strike,upper,small;
        double alpha=1,strokeAlpha=1,markAlpha;
        State(int size,int weight,int color){this.size=size;this.weight=weight;this.color=color;}
        State copy(){try{return (State)clone();}catch(CloneNotSupportedException e){throw new AssertionError(e);}}
        Span span(String text,int at){return new Span(text,at,weight,italic,color,alpha,underline,strike,strokeColor,strokeSize,strokeAlpha,markColor,markAlpha);}
    }
    public static Span literal(String text,int size,int weight,int color){return new State(size,weight,color).span(text,size);}
    public static List<Span> parse(String s,int size,int weight,int color){
        var spans=strict(s,size,weight,color);
        return spans!=null?spans:List.of(literal(s,size,weight,color));
    }
    public static String plain(String s){
        var spans=strict(s,14,500,0);if(spans==null)return s;
        StringBuilder out=new StringBuilder();for(var span:spans)out.append(span.text());
        return out.toString();
    }
    private static List<Span> strict(String s,int size,int weight,int color){
        var out=new ArrayList<Span>();var text=new StringBuilder();var stack=new ArrayDeque<Frame>();State cur=new State(size,weight,color);
        for(int i=0,n=s.length();i<n;){
            char c=s.charAt(i);
            if(c=='<'){
                if(s.startsWith("<!--",i)){int end=s.indexOf("-->",i+4);if(end<0)return null;i=end+3;continue;}
                int end=s.indexOf('>',i);if(end<0)return null;
                String tag=s.substring(i+1,end);i=end+1;
                if(tag.startsWith("/")){
                    String name=tag.substring(1).strip().toLowerCase(Locale.ROOT);
                    if(stack.isEmpty()||!stack.peek().name().equals(name))return null;
                    flush(out,text,cur);cur=stack.pop().previous();continue;
                }
                Matcher m=TAG.matcher(tag);if(!m.matches())return null;
                String name=m.group(1).toLowerCase(Locale.ROOT);boolean closed=!m.group(3).isEmpty();
                if(name.equals("br")&&closed){text.append('\n');continue;}
                flush(out,text,cur);
                State next=applied(cur,name,attrs(m.group(2)));if(next==null)return null;
                if(!closed){stack.push(new Frame(name,cur));cur=next;}
                continue;
            }
            if(c=='&'){
                int semi=s.indexOf(';',i);
                String decoded=semi>i&&semi-i<=10?entity(s.substring(i+1,semi)):null;
                if(decoded!=null){text.append(decoded);i=semi+1;continue;}
            }
            text.append(c);i++;
        }
        if(!stack.isEmpty())return null;
        flush(out,text,cur);
        return out;
    }
    private static Map<String,String> attrs(String raw){
        Map<String,String> out=new HashMap<>();Matcher m=ATTR.matcher(raw);
        while(m.find())out.put(m.group(1).toLowerCase(Locale.ROOT),m.group(2)!=null?m.group(2):m.group(3));
        return out;
    }
    private static State applied(State from,String name,Map<String,String> a){
        State s=from.copy();
        switch(name){
            case "b"->s.weight=700;
            case "i"->s.italic=true;
            case "u"->s.underline=true;
            case "s"->s.strike=true;
            case "uc","uppercase"->s.upper=true;
            case "sc","smallcaps"->s.small=true;
            case "font"->{
                if(a.containsKey("color")){Integer v=color(a.get("color"));if(v==null)return null;s.color=v;}
                if(a.containsKey("size")){Integer v=integer(a.get("size"));if(v==null)return null;s.size=Math.clamp(v,1,100);}
                if(a.containsKey("weight")){Integer v=weight(a.get("weight"));if(v==null)return null;s.weight=v;}
                if(a.containsKey("transparency")){Double v=number(a.get("transparency"));if(v==null)return null;s.alpha=1-Math.clamp(v,0,1);}
            }
            case "stroke"->{
                s.strokeSize=1;s.strokeColor=0;s.strokeAlpha=1;
                if(a.containsKey("color")){Integer v=color(a.get("color"));if(v==null)return null;s.strokeColor=v;}
                if(a.containsKey("thickness")){Integer v=integer(a.get("thickness"));if(v==null)return null;s.strokeSize=Math.clamp(v,0,8);}
                if(a.containsKey("transparency")){Double v=number(a.get("transparency"));if(v==null)return null;s.strokeAlpha=1-Math.clamp(v,0,1);}
            }
            case "mark"->{
                s.markColor=0xFFFFFF;s.markAlpha=1;
                if(a.containsKey("color")){Integer v=color(a.get("color"));if(v==null)return null;s.markColor=v;}
                if(a.containsKey("transparency")){Double v=number(a.get("transparency"));if(v==null)return null;s.markAlpha=1-Math.clamp(v,0,1);}
            }
            default->{}
        }
        return s;
    }
    private static Integer color(String v){
        double[] c=GuiText.parseColor(v);if(c==null)return null;
        return (int)Math.round(c[0]*255)<<16|(int)Math.round(c[1]*255)<<8|(int)Math.round(c[2]*255);
    }
    private static Integer integer(String v){try{return Integer.parseInt(v.strip());}catch(NumberFormatException e){return null;}}
    private static Double number(String v){try{return Double.parseDouble(v.strip());}catch(NumberFormatException e){return null;}}
    private static Integer weight(String v){Integer named=WEIGHTS.get(v.strip().toLowerCase(Locale.ROOT));return named!=null?named:integer(v);}
    private static String entity(String body){
        if(!body.startsWith("#"))return GuiText.decode("&"+body+";");
        try{
            int cp=body.length()>1&&Character.toLowerCase(body.charAt(1))=='x'?Integer.parseInt(body.substring(2),16):Integer.parseInt(body.substring(1));
            return Character.isValidCodePoint(cp)?new String(Character.toChars(cp)):null;
        }catch(NumberFormatException e){return null;}
    }
    private static void flush(List<Span> out,StringBuilder text,State s){
        if(text.isEmpty())return;
        String t=text.toString();text.setLength(0);
        if(s.upper)t=t.toUpperCase(Locale.ROOT);
        if(!s.small){out.add(s.span(t,s.size));return;}
        int reduced=Math.max(1,(int)(s.size*.8));
        for(int i=0;i<t.length();){
            boolean lower=Character.isLowerCase(t.charAt(i));int j=i;
            while(j<t.length()&&Character.isLowerCase(t.charAt(j))==lower)j++;
            String part=t.substring(i,j);out.add(s.span(lower?part.toUpperCase(Locale.ROOT):part,lower?reduced:s.size));i=j;
        }
    }
}
