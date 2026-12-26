// Default fallback when no .fpvmc files are compiled yet.
// Replaced automatically by FpvMcCompiler in generated_pack.
#ifndef FPV_ANIMS_GLSL
#define FPV_ANIMS_GLSL

bool fpv_eval_custom_matrix(int animId, int bone, float timeSec, out mat4 outMat, out float outFitScale) {
    outMat = mat4(1.0);
    outFitScale = 1.0;
    return false;
}

#endif
