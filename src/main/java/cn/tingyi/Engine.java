package cn.tingyi;

import ai.onnxruntime.*;
import java.util.*;
import java.io.*;
import java.nio.*;
import java.util.function.BooleanSupplier;

public final class Engine implements AutoCloseable {
    static final OrtEnvironment env=OrtEnvironment.getEnvironment();
    final Utterance vocab;
    final Acoustic mel;
    final int[] outputIds;
    private OrtSession asr,encoder,decoder;
    static OrtSession open(File dir,String name,int threads)throws OrtException{
        try(OrtSession.SessionOptions o=new OrtSession.SessionOptions()){
            o.setIntraOpNumThreads(threads);o.setInterOpNumThreads(1);
            o.setCPUArenaAllocator(false);o.setMemoryPatternOptimization(false);
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            return env.createSession(new File(dir,name+".onnx").getAbsolutePath(),o);
        }
    }
    public Engine(File dir)throws Exception{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(new File(dir,"zh.bin"))))){
            outputIds=new int[in.readInt()];for(int i=0;i<outputIds.length;i++)outputIds[i]=in.readInt();
        }
        vocab=new Utterance(new File(dir,"tokens.bin"));
        mel=new Acoustic(new File(dir,"mel.bin"));
        try{
            asr=open(dir,"asr",3);
            encoder=open(dir,"encoder",3);
            decoder=open(dir,"decoder",3);
        }catch(Throwable e){close();throw e;}
    }
    @Override public void close(){
        for(OrtSession s:new OrtSession[]{decoder,encoder,asr})if(s!=null)try{s.close();}catch(Exception ignored){}
    }
    public String recognize(float[] audio)throws OrtException{
        if(audio.length<4000)return "";
        float[][][] x=mel.features(audio);
        try(OnnxTensor t=OnnxTensor.createTensor(env,x);
            OrtSession.Result r=asr.run(Collections.singletonMap("features",t))){
            float[][] score=((float[][][])r.get(0).getValue())[0];
            String alphabet="abcdefghijklmnopqrstuvwxyz éöü’";
            StringBuilder b=new StringBuilder();int last=-1;
            for(int i=0;i<x[0][0].length/2;i++){
                int best=0;
                for(int j=1;j<score.length;j++)if(score[j][i]>score[best][i])best=j;
                if(best==0||best==last)continue;
                last=best;
                if(best==2)break;
                if(best>=3)b.append(alphabet.charAt(best-3));
            }
            return b.toString().trim().replaceAll(" +"," ");
        }
    }
    public String translateUyghur(String original,BooleanSupplier cancelled)throws OrtException{
        if(original.trim().isEmpty())return "";
        long[] ids=vocab.encode(original);
        long[] ones=new long[ids.length];Arrays.fill(ones,1);
        try(OnnxTensor text=OnnxTensor.createTensor(env,new long[][]{ids});
            OnnxTensor mask=OnnxTensor.createTensor(env,new long[][]{ones});
            OnnxTensor empty=OnnxTensor.createTensor(env,FloatBuffer.allocate(0),new long[]{1,16,0,64})){
            Map<String,OnnxTensor> in=new HashMap<>();in.put("input_ids",text);in.put("attention_mask",mask);
            try(OrtSession.Result enc=encoder.run(in)){
                in.clear();in.put("encoder_attention_mask",mask);in.put("encoder_hidden_states",(OnnxTensor)enc.get(0));
                StringBuilder out=new StringBuilder();
                List<String> cacheKeys=new ArrayList<>();
                for(String k:decoder.getInputNames())if(k.startsWith("past_key_values."))cacheKeys.add(k);
                OrtSession.Result first=null,prev=null;
                int next=outputIds.length-1,last=-1,repeats=0;
                try{
                    for(int step=0;step<Math.min(64,ids.length*3+6);step++){
                        if(cancelled.getAsBoolean())return "";
                        for(String k:cacheKeys){
                            OrtSession.Result source=k.contains(".encoder.")?first:prev;
                            in.put(k,source==null?empty:(OnnxTensor)source.get(k.replace("past_key_values.","present.")).get());
                        }
                        long[][] input={step==0?new long[]{2,outputIds.length-1}:new long[]{next}};
                        try(OnnxTensor token=OnnxTensor.createTensor(env,input);
                            OnnxTensor flag=OnnxTensor.createTensor(env,new boolean[]{step>0})){
                            in.put("input_ids",token);in.put("use_cache_branch",flag);
                            OrtSession.Result result=decoder.run(in);
                            if(prev!=null&&prev!=first)prev.close();
                            prev=result;if(first==null)first=result;
                            FloatBuffer logits=((OnnxTensor)result.get(0)).getFloatBuffer();
                            int start=logits.limit()-outputIds.length;
                            float max=Float.NEGATIVE_INFINITY;
                            for(int j=2;j<outputIds.length-1;j++){
                                float v=logits.get(start+j);
                                if(v>max){max=v;next=j;}
                            }
                            if(next==2)break;
                            repeats=last==next?repeats+1:0;if(repeats>=3)break;
                            out.append(vocab.piece(outputIds[next]));last=next;
                            if(out.length()>5 && out.toString().matches("(?s).*(.{1,4})\\1\\1\\1$"))break;
                        }
                    }
                }finally{
                    if(prev!=null&&prev!=first)prev.close();
                    if(first!=null)first.close();
                }
                if(!out.toString().matches("(?s).*[一-鿿0-9a-zA-Z].*"))return "";
                return out.toString().trim().replaceAll("(?<=[一-鿿]),","，").replaceAll("(?<=[一-鿿])\\.$","。").replaceAll("(?<=[一-鿿]) +(?=[一-鿿])","");
            }
        }
    }
}



