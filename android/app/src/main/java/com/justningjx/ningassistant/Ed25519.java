package com.justningjx.ningassistant;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

/** 纯 Java Ed25519（RFC 8032），无第三方依赖，卓易通/老系统可用。
 *  只用于身份签名/验真（偶尔调用），速度足够；私钥种子只存本机。 */
public class Ed25519 {
    private static final BigInteger P = BigInteger.valueOf(2).pow(255).subtract(BigInteger.valueOf(19));
    private static final BigInteger L = BigInteger.valueOf(2).pow(252)
        .add(new BigInteger("27742317777372353535851937790883648493"));
    private static final BigInteger D = new BigInteger(
        "37095705934669439343138083508754565189542113879843219016388785533085940283555");
    private static final BigInteger I = BigInteger.valueOf(2)
        .modPow(P.subtract(BigInteger.ONE).divide(BigInteger.valueOf(4)), P);
    private static final BigInteger BX = new BigInteger(
        "15112221349535400772501151409588531511454012693041857206046113283949847762202");
    private static final BigInteger BY = new BigInteger(
        "46316835694926478169428394003475163141307993866256225615783033603165251855960");

    private static BigInteger mod(BigInteger x){ BigInteger r=x.mod(P); return r; }
    private static BigInteger inv(BigInteger x){ return x.modPow(P.subtract(BigInteger.valueOf(2)),P); }
    private static BigInteger xrecover(BigInteger y){
        BigInteger xx = mod(mod(y.multiply(y)).subtract(BigInteger.ONE)
            .multiply(inv(mod(D.multiply(y).multiply(y)).add(BigInteger.ONE))));
        BigInteger x = xx.modPow(P.add(BigInteger.valueOf(3)).divide(BigInteger.valueOf(8)), P);
        if (!mod(x.multiply(x)).equals(xx)) x = mod(x.multiply(I));
        if (x.testBit(0)) x = P.subtract(x);
        return x;
    }
    // 扩展坐标点 {X,Y,Z,T}
    private static BigInteger[] basePoint(){
        return new BigInteger[]{BX,BY,BigInteger.ONE,mod(BX.multiply(BY))};
    }
    private static BigInteger[] add(BigInteger[] p, BigInteger[] q){
        BigInteger a=mod(mod(p[1].subtract(p[0])).multiply(mod(q[1].subtract(q[0]))));
        BigInteger b=mod(mod(p[1].add(p[0])).multiply(mod(q[1].add(q[0]))));
        BigInteger c=mod(BigInteger.valueOf(2).multiply(D).multiply(p[3]).multiply(q[3]));
        BigInteger d=mod(BigInteger.valueOf(2).multiply(p[2]).multiply(q[2]));
        BigInteger e=mod(b.subtract(a)), f=mod(d.subtract(c)), g=mod(d.add(c)), h=mod(b.add(a));
        return new BigInteger[]{mod(e.multiply(f)),mod(g.multiply(h)),mod(f.multiply(g)),mod(e.multiply(h))};
    }
    private static BigInteger[] scalarmult(BigInteger[] p, BigInteger e){
        BigInteger[] q={BigInteger.ZERO,BigInteger.ONE,BigInteger.ONE,BigInteger.ZERO};
        for(int i=e.bitLength()-1;i>=0;i--){
            q=add(q,q);
            if(e.testBit(i)) q=add(q,p);
        }
        return q;
    }
    private static byte[] encodePoint(BigInteger[] p){
        BigInteger zinv=inv(p[2]);
        BigInteger x=mod(p[0].multiply(zinv)), y=mod(p[1].multiply(zinv));
        byte[] out=toLittle(y,32);
        if(x.testBit(0)) out[31]|=(byte)0x80;
        return out;
    }
    private static BigInteger[] decodePoint(byte[] s){
        if(s.length!=32) return null;
        byte[] copy=s.clone(); boolean xOdd=(copy[31]&0x80)!=0; copy[31]&=0x7f;
        BigInteger y=fromLittle(copy);
        if(y.compareTo(P)>=0) return null;
        BigInteger x=xrecover(y);
        if(x.testBit(0)!=xOdd) x=P.subtract(x);
        return new BigInteger[]{x,y,BigInteger.ONE,mod(x.multiply(y))};
    }
    private static byte[] toLittle(BigInteger v,int len){
        byte[] out=new byte[len];
        for(int i=0;i<len;i++){ out[i]=(byte)v.intValue(); v=v.shiftRight(8); }
        return out;
    }
    private static BigInteger fromLittle(byte[] b){
        BigInteger v=BigInteger.ZERO;
        for(int i=b.length-1;i>=0;i--) v=v.shiftLeft(8).add(BigInteger.valueOf(b[i]&0xff));
        return v;
    }
    private static byte[] sha512(byte[]... parts){
        try{
            MessageDigest md=MessageDigest.getInstance("SHA-512");
            for(byte[] p:parts) md.update(p);
            return md.digest();
        }catch(Exception e){ throw new RuntimeException(e); }
    }
    private static BigInteger clampScalar(byte[] h){
        byte[] a=Arrays.copyOfRange(h,0,32);
        a[0]&=(byte)248; a[31]&=(byte)127; a[31]|=(byte)64;
        return fromLittle(a);
    }
    public static byte[] newSeed(){
        byte[] s=new byte[32]; new SecureRandom().nextBytes(s); return s;
    }
    public static byte[] publicKey(byte[] seed){
        byte[] h=sha512(seed);
        return encodePoint(scalarmult(basePoint(),clampScalar(h)));
    }
    public static byte[] sign(byte[] seed, byte[] msg){
        byte[] h=sha512(seed);
        BigInteger a=clampScalar(h);
        byte[] pub=encodePoint(scalarmult(basePoint(),a));
        BigInteger r=fromLittle(sha512(Arrays.copyOfRange(h,32,64),msg)).mod(L);
        byte[] rEnc=encodePoint(scalarmult(basePoint(),r));
        BigInteger k=fromLittle(sha512(rEnc,pub,msg)).mod(L);
        BigInteger s=r.add(k.multiply(a)).mod(L);
        byte[] out=new byte[64];
        System.arraycopy(rEnc,0,out,0,32);
        System.arraycopy(toLittle(s,32),0,out,32,32);
        return out;
    }
    public static boolean verify(byte[] pub, byte[] msg, byte[] sig){
        try{
            if(pub==null||sig==null||pub.length!=32||sig.length!=64) return false;
            BigInteger[] aPoint=decodePoint(pub);
            byte[] rEnc=Arrays.copyOfRange(sig,0,32);
            BigInteger[] rPoint=decodePoint(rEnc);
            BigInteger s=fromLittle(Arrays.copyOfRange(sig,32,64));
            if(aPoint==null||rPoint==null||s.compareTo(L)>=0) return false;
            BigInteger k=fromLittle(sha512(rEnc,pub,msg)).mod(L);
            BigInteger[] left=scalarmult(basePoint(),s);
            BigInteger[] right=add(rPoint,scalarmult(aPoint,k));
            // 比较仿射坐标
            BigInteger lx=mod(left[0].multiply(inv(left[2]))), ly=mod(left[1].multiply(inv(left[2])));
            BigInteger rx=mod(right[0].multiply(inv(right[2]))), ry=mod(right[1].multiply(inv(right[2])));
            return lx.equals(rx)&&ly.equals(ry);
        }catch(Exception e){ return false; }
    }
    public static String hex(byte[] b){
        StringBuilder sb=new StringBuilder();
        for(byte x:b) sb.append(String.format("%02x",x));
        return sb.toString();
    }
    public static byte[] unhex(String s){
        if(s==null||s.length()%2!=0) return null;
        byte[] out=new byte[s.length()/2];
        for(int i=0;i<out.length;i++){
            int v=Integer.parseInt(s.substring(i*2,i*2+2),16);
            out[i]=(byte)v;
        }
        return out;
    }
}
