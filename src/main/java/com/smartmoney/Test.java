package com.smartmoney;

import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;

public class Test {
    public static void main(String[] args) {
        ConcurrentLinkedDeque queue = new ConcurrentLinkedDeque();
        new Thread(()->{
            long lastTimeStamp = new Date().getTime();
            while (true){
                List<String> priceList = new ArrayList<>();
                for (int i=0;  i<1000; i++){
                    float price = new Random().nextFloat();
                    int buySum = new Random().nextInt();
                    priceList.add(String.valueOf(price)+"-"+String.valueOf(buySum));
                    long timestamp = new Date().getTime();
                    if (timestamp-lastTimeStamp>100){
                        lastTimeStamp = new Date().getTime();
                        break;
                    }
                }
                queue.add(priceList);

            }});

        new Thread(()->{
            while (true){
                List<String> priceList = (List<String>) queue.getLast();
                if (priceList.isEmpty()){
                    continue;
                }
                HashMap map = new HashMap();
                for (int i = 0; i<priceList.size(); i++){
                    String priceDetail = priceList.get(i);

                    String[] priceSlice = priceDetail.split("-");
                    if(priceSlice.length == 2){
                        map.put(priceSlice[0],priceSlice[1]);
                    }
                }

                if (map.size()>0){
                    Set<Map.Entry<String,String>> resultSet = map.entrySet();
                    for (int i =0;i<resultSet.size();i++){
                        System.out.printf(resultSet.toArray()[i].toString());
                    }
                }
            }

        });
    }
}
