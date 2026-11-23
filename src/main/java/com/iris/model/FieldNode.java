package com.iris.model;
import java.util.*;
public final class FieldNode{
 private final String id,name,value,original,note;private final boolean sensitive;private final List<FieldNode> children;
 public FieldNode(String id,String name,String value,String original,String note,boolean sensitive,List<FieldNode> children){this.id=id;this.name=name;this.value=value;this.original=original;this.note=note;this.sensitive=sensitive;this.children=List.copyOf(children);}
 public static FieldNode leaf(String i,String n,String v){return new FieldNode(i,n,v,v,"",false,List.of());}
 public static FieldNode node(String i,String n,String v,List<FieldNode> c){return new FieldNode(i,n,v,v,"",false,c);}
 public String id(){return id;}public String name(){return name;}public String value(){return value;}public String original(){return sensitive?"[OCULTO]":original;}public String note(){return note;}public List<FieldNode> children(){return children;}
 public String toString(){return id+(name.isBlank()?"":" · "+name)+(value.isBlank()?"":" = "+value);}
}
