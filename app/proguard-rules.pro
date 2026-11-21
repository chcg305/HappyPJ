# 릴리스 빌드(R8)가 이름을 바꾸거나 지우면 안 되는 것들. 빌드 규칙이라 앱 화면 코드와 상관없이 한 곳에서 지킨다.

# Firestore 는 문서를 이 클래스들의 필드 이름으로 읽고 쓴다(toObject · set). 이름이 바뀌면 저장된 문서와 어긋난다
-keep class com.kookmin.happyproject.model.** { *; }
-keepclassmembers class com.kookmin.happyproject.model.** { *; }

# 크래시 로그에서 줄 번호를 알아볼 수 있게 한다
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile
