#!/bin/bash
# 机会扫描脚本

cd ~/smart-money-tracker

# 运行扫描
# 参数: funding | whale | newtoken | all (默认)
MODE=${1:-all}

# 使用 classes 目录运行（IDEA 编译）
java -cp "target/classes:$HOME/.m2/repository/com/squareup/okhttp3/okhttp/4.12.0/okhttp-4.12.0.jar:$HOME/.m2/repository/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar:$HOME/.m2/repository/org/xerial/sqlite-jdbc/3.45.1.0/sqlite-jdbc-3.45.1.0.jar:$HOME/.m2/repository/org/slf4j/slf4j-api/2.0.11/slf4j-api-2.0.11.jar:$HOME/.m2/repository/ch/qos/logback/logback-classic/1.4.14/logback-classic-1.4.14.jar:$HOME/.m2/repository/ch/qos/logback/logback-core/1.4.14/logback-core-1.4.14.jar:$HOME/.m2/repository/com/squareup/okio/okio/3.6.0/okio-3.6.0.jar:$HOME/.m2/repository/com/squareup/okio/okio-jvm/3.6.0/okio-jvm-3.6.0.jar:$HOME/.m2/repository/org/jetbrains/kotlin/kotlin-stdlib-jdk8/1.9.10/kotlin-stdlib-jdk8-1.9.10.jar:$HOME/.m2/repository/org/jetbrains/kotlin/kotlin-stdlib/1.9.10/kotlin-stdlib-1.9.10.jar:$HOME/.m2/repository/org/jetbrains/kotlin/kotlin-stdlib-jdk7/1.9.10/kotlin-stdlib-jdk7-1.9.10.jar" \
    com.smartmoney.OpportunityScanner $MODE
