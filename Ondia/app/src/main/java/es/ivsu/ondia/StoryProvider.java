package es.ivsu.ondia;

import android.app.Activity;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import android.util.Base64;
import java.io.*;
import java.util.UUID;

/** Solo sirve imágenes exportadas expresamente con el botón Compartir. */
public final class StoryProvider extends ContentProvider {
    private static final String AUTH="es.ivsu.ondia.stories";
    private static File dir(Context c){return new File(c.getCacheDir(),"stories");}
    static void share(MainActivity activity,String data){
        if(data.length()>6000000||!data.startsWith("iVBORw0KGgo"))return;
        new Thread(()->{
            try{
                File folder=dir(activity);folder.mkdirs();
                File[] old=folder.listFiles();
                if(old!=null)for(File f:old)if(f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
                File image=new File(folder,UUID.randomUUID()+".png");
                try(FileOutputStream file=new FileOutputStream(image)){file.write(Base64.decode(data,Base64.DEFAULT));}
                Uri uri=Uri.parse("content://"+AUTH+"/"+image.getName());
                Intent share=new Intent(Intent.ACTION_SEND).setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                share.setClipData(ClipData.newRawUri("Ondia",uri));
                activity.runOnUiThread(()->{
                    if(!activity.active())return;
                    try{activity.startActivity(Intent.createChooser(share,"Compartir esta pantalla"));}
                    catch(RuntimeException e){activity.emit("msg","No hay una app para compartir la imagen.");}
                });
            }catch(Exception e){activity.runOnUiThread(()->activity.emit("msg","No se pudo crear la imagen."));}
        },"Ondia-story").start();
    }
    private File path(Uri uri){
        String name=uri.getLastPathSegment();
        if(!AUTH.equals(uri.getAuthority())||name==null||uri.getPathSegments().size()!=1||!name.matches("[a-f0-9-]{36}\\.png"))throw new IllegalArgumentException();
        return new File(dir(getContext()),name);
    }
    @Override public boolean onCreate(){return true;}
    @Override public String getType(Uri uri){return "image/png";}
    @Override public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException{
        if(!"r".equals(mode))throw new FileNotFoundException();
        return ParcelFileDescriptor.open(path(uri),ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri uri,String[] fields,String filter,String[] args,String sort){
        File f=path(uri);
        if(fields==null)fields=new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE};
        MatrixCursor c=new MatrixCursor(fields);
        MatrixCursor.RowBuilder b=c.newRow();
        for(String k:fields)b.add(OpenableColumns.SIZE.equals(k)?(Object)f.length():OpenableColumns.DISPLAY_NAME.equals(k)?"Ondia-Wrapped.png":null);
        return c;
    }
    @Override public Uri insert(Uri uri,ContentValues v){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String s,String[] args){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues v,String s,String[] args){throw new UnsupportedOperationException();}
}
