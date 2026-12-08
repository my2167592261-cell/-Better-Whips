#version 150
uniform vec4 ColorModulator;
in vec2 gridPosition;
in vec4 originalColor;
flat in vec2 phase;
flat in vec4 inverseBasis;
flat in vec3 vertexAlpha;
flat in int mode;
out vec4 fragColor;
void main(){
    if(mode<0){fragColor=originalColor*ColorModulator;return;}
    // Perspective-correct local grid coordinates are directly interpolated.
    // The affine inverse was computed per vertex, not via screen derivatives.
    vec2 p=floor(gridPosition+phase)+vec2(.5)-phase;
    vec2 b=vec2(dot(inverseBasis.xy,p),dot(inverseBasis.zw,p));
    float a=1.0-b.x-b.y;
    if(b.x< -0.00005||b.y< -0.00005||a< -0.00005||(mode==1&&b.y<=0.00005))discard;
    float alpha=clamp(dot(max(vec3(a,b),vec3(0.0)),vertexAlpha),0.0,1.0);
    if(alpha<.004)discard;
    fragColor=vec4(originalColor.rgb,alpha)*ColorModulator;
}
