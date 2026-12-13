package cn.tingyi;
import java.io.*;
import java.util.Arrays;

/** 22.05 kHz mono, pre-emphasis, centered 1024-point Hann STFT and 128 Mel rows. */
final class Acoustic {
    private final float[][] mel=new float[128][513];
    private final int[] first=new int[128],last=new int[128];
    private final double[] win=new double[1024],cos=new double[512],sin=new double[512];
    Acoustic(File bank)throws IOException{
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(bank)))){
            for(int k=0;k<128;k++){
                first[k]=513;
                for(int i=0;i<=512;i++){
                    mel[k][i]=in.readFloat();
                    if(mel[k][i]>0){first[k]=Math.min(first[k],i);last[k]=i;}
                }
            }
        }
        for(int i=0;i<1024;i++){
            double a=2*Math.PI*i/1024;
            win[i]=0.5-0.5*Math.cos(a);
            if(i<512){cos[i]=Math.cos(a);sin[i]=-Math.sin(a);}
        }
    }
    private void fft(double[] r,double[] im){
        for(int i=0;i<1024;i++){
            int j=Integer.reverse(i)>>>22;
            if(i<j){double a=r[i];r[i]=r[j];r[j]=a;}
        }
        for(int h=1;h<1024;h*=2)for(int i=0;i<1024;i+=h*2)
            for(int k=0;k<h;k++){
                int a=i+k,b=a+h,t=k*(512/h);
                double x=cos[t]*r[b]-sin[t]*im[b], y=cos[t]*im[b]+sin[t]*r[b];
                r[b]=r[a]-x;im[b]=im[a]-y;r[a]+=x;im[a]+=y;
            }
    }
    float[][][] features(float[] x){
        int n=x.length/200+1;
        float[][] m=new float[128][n];double[] r=new double[1024],im=new double[1024];
        double min=1,max=-1;
        for(float a:x){min=Math.min(min,a);max=Math.max(max,a);}
        double span=Math.max(max-min,1e-7);
        double[] y=new double[x.length];
        for(int i=1;i<x.length;i++)y[i]=((x[i]-min)-0.97*(x[i-1]-min))/span;
        y[0]=(3*(x[0]-min)-(x[1]-min))/span;
        double peak=-100;
        for(int t=0;t<n;t++){
            Arrays.fill(im,0);
            for(int i=0;i<1024;i++){int j=200*t-512+i;r[i]=j<0||j>=x.length?0:y[j]*win[i];}
            fft(r,im);
            for(int i=0;i<=512;i++)r[i]=r[i]*r[i]+im[i]*im[i];
            for(int k=0;k<128;k++){
                double p=0;
                for(int i=first[k];i<=last[k];i++)p+=mel[k][i]*r[i];
                m[k][t]=(float)(10*Math.log10(Math.max(1e-10,p)));peak=Math.max(peak,m[k][t]);
            }
        }
        double sum=0,sq=0;
        for(float[] row:m)for(int t=0;t<n;t++){
            double p=Math.max(peak-80,row[t]);row[t]=(float)p;sum+=p;sq+=p*p;
        }
        double mean=sum/(128*n),sd=Math.sqrt(Math.max(sq/(128*n)-mean*mean,1e-8));
        for(float[] row:m)for(int t=0;t<n;t++)row[t]=(float)((row[t]-mean)/sd);
        return new float[][][]{m};
    }
}
