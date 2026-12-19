package android.util;
import java.io.*;
import java.nio.file.Files;
public class AtomicFile {
    private final File file;
    public AtomicFile(File file){this.file=file;}
    public byte[] readFully() throws IOException{return Files.readAllBytes(file.toPath());}
    public FileOutputStream startWrite() throws IOException{return new FileOutputStream(file);}
    public void finishWrite(FileOutputStream s) throws IOException{s.close();}
    public void failWrite(FileOutputStream s) throws IOException{s.close();}
}
