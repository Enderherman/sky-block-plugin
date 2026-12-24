import org.objectweb.asm.*;
import java.nio.file.*;
public class Patch {
  public static void main(String[] a) throws Exception {
    byte[] in = Files.readAllBytes(Path.of(a[0]));
    ClassReader cr = new ClassReader(in);
    ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_MAXS);
    final int[] hit = {0};
    cr.accept(new ClassVisitor(Opcodes.ASM9, cw) {
      public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
        MethodVisitor mv = super.visitMethod(acc, name, desc, sig, ex);
        if (name.equals("createConfirmation") && desc.equals("(Ljava/util/function/Consumer;Lworld/bentobox/bentobox/api/user/User;Ljava/lang/String;Ljava/lang/String;)V")) {
          hit[0]++;
          mv.visitCode();
          for (int i = 0; i < 4; i++) mv.visitVarInsn(Opcodes.ALOAD, i);
          mv.visitMethodInsn(Opcodes.INVOKESTATIC, "world/bentobox/magiccobblestonegenerator/panels/SGConfirmGui", "open", desc, false);
          mv.visitInsn(Opcodes.RETURN);
          mv.visitMaxs(0, 0);
          mv.visitEnd();
          return null; // drop original body
        }
        return mv;
      }
    }, 0);
    if (hit[0] != 1) throw new RuntimeException("method not found: " + hit[0]);
    Files.write(Path.of(a[1]), cw.toByteArray());
  }
}
