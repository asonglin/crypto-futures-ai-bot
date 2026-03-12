#!/bin/bash
# Smart Money Tracker 运行脚本

cd ~/smart-money-tracker

# 确保 jar 包存在
if [ ! -f "target/smart-money-tracker-1.0-SNAPSHOT.jar" ]; then
    echo "Building project..."
    mvn clean package -DskipTests -q
fi

# 运行
java -jar target/smart-money-tracker-1.0-SNAPSHOT.jar "$@"
