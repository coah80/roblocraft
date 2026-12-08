package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.*;
import java.util.*;

public final class GuiFonts {
    static final int[] LEGACY_STEPS={8,9,10,11,12,14,18,24,36,48};
    static final Map<String,String[]> FAMILY=new HashMap<>();
    static final Map<String,Integer> WEIGHT_SPLIT=new HashMap<>();

    static void fam(String family,String... enums){
        for(String e:enums)FAMILY.put(e,family.contains("://")?new String[]{family}:new String[]{"rbxasset://fonts/families/"+family+".json"});
    }

    static {
        fam("SourceSansPro","SourceSans","SourceSansBold","SourceSansLight","SourceSansItalic","SourceSansSemibold","Legacy");
        fam("GothamSSm","Gotham","GothamMedium","GothamBold","GothamBlack");
        fam("Montserrat","Montserrat","MontserratMedium","MontserratBold","MontserratBlack");
        fam("Arial","Arial","ArialBold");
        fam("Inconsolata","Code");
        fam("BuilderSans","BuilderSans","BuilderSansMedium","BuilderSansBold","BuilderSansExtraBold");
        fam("Roboto","Roboto");
        fam("RobotoCondensed","RobotoCondensed");
        fam("RobotoMono","RobotoMono");
        fam("Arimo","Arimo","ArimoBold");
        fam("Ubuntu","Ubuntu");
        fam("Nunito","Nunito");
        fam("Oswald","Oswald");
        fam("JosefinSans","JosefinSans");
        fam("Jura","Jura");
        fam("Kalam","Kalam");
        fam("Merriweather","Merriweather");
        fam("TitilliumWeb","TitilliumWeb");
        fam("Sarpanch","Sarpanch");
        fam("GrenzeGotisch","GrenzeGotisch");
        fam("AccanthisADFStd","Bodoni");
        fam("Guru","Garamond");
        fam("ComicNeueAngular","Cartoon");
        fam("HighwayGothic","Highway");
        fam("Zekton","SciFi");
        fam("PressStart2P","Arcade");
        fam("Balthazar","Fantasy");
        fam("RomanAntique","Antique");
        fam("AmaticSC","AmaticSC");
        fam("Bangers","Bangers");
        fam("Creepster","Creepster");
        fam("DenkOne","DenkOne");
        fam("Fondamento","Fondamento");
        fam("FredokaOne","FredokaOne");
        fam("IndieFlower","IndieFlower");
        fam("LuckiestGuy","LuckiestGuy");
        fam("Michroma","Michroma");
        fam("PatrickHand","PatrickHand");
        fam("PermanentMarker","PermanentMarker");
        fam("SpecialElite","SpecialElite");
    }

    public static String familyOf(String enumName){
        String[] f=FAMILY.get(enumName);
        if(f!=null)return f[0];
        return "rbxasset://fonts/families/"+enumName+".json";
    }

    public static int weightOf(String enumName){
        if(enumName.endsWith("ExtraLight"))return 200;
        if(enumName.endsWith("ExtraBold"))return 800;
        if(enumName.endsWith("Light"))return 300;
        if(enumName.endsWith("Medium"))return 500;
        if(enumName.endsWith("Semibold"))return 600;
        if(enumName.endsWith("Bold"))return 700;
        if(enumName.endsWith("Black")||enumName.endsWith("Heavy"))return 900;
        if(enumName.endsWith("Thin"))return 100;
        return 400;
    }

    public static int styleOf(String enumName){
        return enumName.endsWith("Italic")?1:0;
    }

    public static RbxFont enumFont(String enumName){
        if(enumName==null)return new RbxFont("rbxasset://fonts/families/SourceSansPro.json",400,0);
        if(enumName.equals("Legacy"))return new RbxFont("rbxasset://fonts/families/LegacyArial.json",400,0);
        return new RbxFont(familyOf(enumName),weightOf(enumName),styleOf(enumName));
    }

    public static String fontToEnum(RbxFont f){
        if(f==null||f.family.endsWith("LegacyArial.json"))return "Legacy";
        int w=f.weight==null?400:f.weight.value,s=f.style==null?0:f.style.value;
        for(var en:FAMILY.entrySet()){
            String name=en.getKey();
            if(!name.equals("Legacy")&&en.getValue()[0].equals(f.family)&&weightOf(name)==w&&styleOf(name)==s&&RbxEnumItem.get("Font",name)!=null)return name;
        }
        return RbxEnumItem.get("Font","Unknown")!=null?"Unknown":"Legacy";
    }

    public static String shippedWeight(RbxFont f){
        if(f==null)return null;
        if(!f.family.endsWith("SourceSansPro.json"))return null;
        int w=f.weight==null?400:f.weight.value;
        if(f.style!=null&&f.style.value==1)return null;
        if(w<=350)return "light";
        if(w>=700)return "bold";
        if(w>=550)return "semibold";
        return "regular";
    }

    public static boolean isLegacyFamily(RbxFont f){
        return f!=null&&(f.family.endsWith("SourceSansPro.json")||f.family.endsWith("Arial.json"));
    }

    public static int legacyStep(int size){
        int best=LEGACY_STEPS[0];
        for(int s:LEGACY_STEPS)if(Math.abs(s-size)<Math.abs(best-size))best=s;
        return best;
    }

    public static String sizeToFontSize(float size){
        int s=Math.round(size);
        String exact="Size"+s;
        if(RbxEnumItem.get("FontSize",exact)!=null)return exact;
        for(int c:new int[]{8,9,10,11,12,14,18,24,28,32,36,42,48,60,96})if(c>=s)return "Size"+c;
        return "Size96";
    }

    public static double fontSizeToSize(String name){
        if(name.startsWith("Size")){
            try{
                return Double.parseDouble(name.substring(4));
            } catch(NumberFormatException ignored){
            }
        }
        return 8;
    }
}
