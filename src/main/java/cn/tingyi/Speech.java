package cn.tingyi;
import ai.onnxruntime.*;
import java.util.*;
import java.io.File;
import java.nio.LongBuffer;

/** One Silero VAD stream. Feed exactly 512 samples at 16 kHz. */
public final class Speech implements AutoCloseable {
    private final OrtSession net;
    private float[][][] state;
    private final float[][] samples=new float[1][576];
    public Speech(File dir)throws OrtException{net=Engine.open(dir,"vad",1);reset();}
    public void reset(){state=new float[2][1][128];Arrays.fill(samples[0],0);}
    public float probability(float[] block)throws OrtException{
        System.arraycopy(block,0,samples[0],64,512);
        try(OnnxTensor x=OnnxTensor.createTensor(Engine.env,samples);
            OnnxTensor h=OnnxTensor.createTensor(Engine.env,state);
            OnnxTensor sr=OnnxTensor.createTensor(Engine.env,LongBuffer.wrap(new long[]{16000}),new long[0])){
            Map<String,OnnxTensor> in=new HashMap<>();
            in.put("input",x);in.put("state",h);in.put("sr",sr);
            try(OrtSession.Result r=net.run(in)){
                state=(float[][][])r.get(1).getValue();
                System.arraycopy(samples[0],512,samples[0],0,64);
                return ((float[][])r.get(0).getValue())[0][0];
            }
        }
    }
    public void close()throws OrtException{net.close();}
}
