package cn.tingyi;

import java.io.*;
import java.util.*;
import java.text.Normalizer;

/** NLLB BPE restricted to the Arabic-script alphabet produced by our recognizer. */
final class Utterance {
    private final String[] words;
    private final Map<Character,Integer> chars = new HashMap<>();
    private final HashMap<Long,Long> merges = new HashMap<>();
    private static long key(int a,int b){return ((long)a<<32)|b;}
    Utterance(File file) throws IOException {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
            words=new String[in.readInt()];
            for(int i=0;i<words.length;i++){
                byte[] raw=new byte[in.readUnsignedShort()];in.readFully(raw);
                words[i]=new String(raw,java.nio.charset.StandardCharsets.UTF_8);
                if(words[i].length()==1)chars.put(words[i].charAt(0),i);
            }
            int n=in.readInt();
            for(int i=0;i<n;i++)merges.put(key(in.readInt(),in.readInt()),key(i,in.readInt()));
        }
    }
    String piece(int i){return i>=4&&i<words.length ? words[i].replace('▁',' '):"";}
    long[] encode(String text){
        ArrayList<Integer> ids=new ArrayList<>();ids.add(256187);
        for(String w:Normalizer.normalize(text.trim(),Normalizer.Form.NFKC).split(" +")){
            List<Integer> t=new ArrayList<>();
            for(char c:("▁"+w).toCharArray())t.add(chars.getOrDefault(c,3));
            while(t.size()>1){
                long best=Long.MAX_VALUE;int pos=-1;
                for(int j=1;j<t.size();j++){
                    long r=merges.getOrDefault(key(t.get(j-1),t.get(j)),Long.MAX_VALUE);
                    if(r<best){best=r;pos=j;}
                }
                if(pos<0)break;
                t.set(pos-1,(int)best);t.remove(pos);
            }
            ids.addAll(t);
        }
        ids.add(2);
        long[] out=new long[ids.size()];for(int i=0;i<out.length;i++)out[i]=ids.get(i);
        return out;
    }
    static String arabic(String latin){
        String clean=latin.replace('’','\'').replace("j","c").replace("ng","ñ").replace("n'g","ng")
            .replace("ch","ç").replace("zh","j").replace("sh","ş").replace("gh","ğ").replace("w","v");
        String a="aebptcçxdrzjsşfñlmhouöüvéiyqkgnğ",b="اەبپتجچخدرزژسشفڭلمھوۇۆۈۋېىيقكگنغ";
        StringBuilder out=new StringBuilder();boolean vowel=true;
        for(char c:clean.toCharArray()){
            int i=a.indexOf(c);
            boolean v="aeéiouöü".indexOf(c)>=0;
            if(v&&vowel)out.append('ئ');
            if(i>=0)out.append(b.charAt(i));else if(c==' ')out.append(' ');
            vowel=v||i<0;
        }
        return out.toString().trim();
    }
}
