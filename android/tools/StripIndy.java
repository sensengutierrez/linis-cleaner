import org.jetbrains.org.objectweb.asm.*;
import java.nio.file.*;
import java.util.*;
/** Removes methods that use invokedynamic (dx can't desugar them; they'd crash on Android). */
public class StripIndy {
  public static void main(String[] a) throws Exception {
    Path p = Paths.get(a[0]);
    byte[] in = Files.readAllBytes(p);
    Set<String> bad = new HashSet<>();
    new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
      public MethodVisitor visitMethod(int acc, String n, String d, String s, String[] e) {
        String key = n + d;
        return new MethodVisitor(Opcodes.ASM9) {
          public void visitInvokeDynamicInsn(String n2, String d2, Handle h, Object... args) { bad.add(key); }
        };
      }
    }, 0);
    ClassWriter cw = new ClassWriter(0);
    new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9, cw) {
      public MethodVisitor visitMethod(int acc, String n, String d, String s, String[] e) {
        if (bad.contains(n + d)) { System.out.println("  stripped " + n + d); return null; }
        return super.visitMethod(acc, n, d, s, e);
      }
    }, 0);
    Files.write(p, cw.toByteArray());
  }
}
