package dev.spider.hypermorph;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.io.*;

final class ClockFont {
    static final Uri URI=Prefs.URI.buildUpon().appendPath("font").build();
    private static Typeface cached;
    private static int revision;
    static File file(Context ctx){
        return new File(ctx.createDeviceProtectedStorageContext().getFilesDir(),"clock.font");
    }
    static synchronized Typeface get(Context ctx,int id){
        if(id<=0)return null;
        if(id==revision)return cached;
        try(ParcelFileDescriptor fd=ctx.getContentResolver().openFileDescriptor(URI,"r")){
            cached=new Typeface.Builder(fd.getFileDescriptor()).build();revision=id;return cached;
        }catch(Exception ignored){return null;}
    }
    static synchronized String install(Context ctx,Uri uri){
        if(!"content".equals(uri.getScheme()))return "Choose a font in Files";
        File candidate=null;
        try{
            candidate=File.createTempFile("imported",".font",file(ctx).getParentFile());
            try(InputStream in=ctx.getContentResolver().openInputStream(uri);
                FileOutputStream out=new FileOutputStream(candidate)){
                byte[] chunk=new byte[16384];int size=0;
                for(int n;(n=in.read(chunk))!=-1;){
                    if((size+=n)>10*1024*1024)throw new IOException();
                    out.write(chunk,0,n);
                }
            }
            try(DataInputStream input=new DataInputStream(new FileInputStream(candidate))){
                int magic=input.readInt();
                if(magic!=0x10000 && magic!=0x4f54544f && magic!=0x74727565)throw new IOException();
            }
            try(FileInputStream input=new FileInputStream(candidate)){
                Typeface f=new Typeface.Builder(input.getFD()).build();
                if(f==null)throw new IOException();
                Paint paint=new Paint();paint.setTypeface(f);paint.setTextSize(128);
                for(char c='0';c<=':';c++){
                    Path p=new Path();paint.getTextPath(""+c,0,1,0,0,p);
                    if(p.isEmpty())throw new IOException();
                }
            }
            Files.move(candidate.toPath(),file(ctx).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            SharedPreferences p=Prefs.data(ctx);
            p.edit().putInt("fontRevision",p.getInt("fontRevision",0)+1).apply();
            ctx.sendBroadcast(new Intent(Prefs.ACTION).setPackage("com.android.systemui"));
            return "Font imported. Reopen the lock screen editor and select Imported font.";
        }catch(Exception e){
            if(candidate!=null)candidate.delete();
            return "Choose a TTF or OTF with clock digits, up to 10 MB";
        }
    }
}
