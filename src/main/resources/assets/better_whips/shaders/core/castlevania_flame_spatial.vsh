#version 150
in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;
in vec3 Normal;
uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
out vec2 gridPosition;
out vec4 originalColor;
flat out vec2 phase;
flat out vec4 inverseBasis;
flat out vec3 vertexAlpha;
flat out int mode;
void main(){
    gl_Position=ProjMat*ModelViewMat*vec4(Position,1.0);
    gridPosition=UV0;
    if(Normal.z<0.0){
        mode=-1;originalColor=Color;phase=vec2(0.0);inverseBasis=vec4(0.0);vertexAlpha=vec3(0.0);return;
    }
    int flags=int(Color.b*255.0+0.5);
    mode=flags%2;
    originalColor=vec4(flags>=2?vec3(255.0,133.0,27.0)/255.0:vec3(231.0,42.0,21.0)/255.0,Color.a);
    phase=Color.rg;
    vec2 b=vec2(UV1)/1024.0,c=vec2(UV2)/1024.0;
    float det=b.x*c.y-b.y*c.x;
    inverseBasis=vec4(c.y,-c.x,-b.y,b.x)/det;
    vertexAlpha=vec3(Color.a,Normal.x,Normal.y);
}
