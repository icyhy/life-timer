package org.lifetimer.app;

import java.math.*;
import java.util.Map;

/** A bounded calculator. No evaluation of strings as code, property access, or calls outside the whitelist. */
public final class Expression {
    private final String text;
    private final Map<String,BigDecimal> variables;
    private int index=0, depth=0;
    private boolean checkingSyntax;
    private static final MathContext MC=MathContext.DECIMAL64;

    private Expression(String text, Map<String,BigDecimal> variables) {
        if(text.length()>300) throw new IllegalArgumentException("公式最多 300 个字符");
        this.text=text.replace('−','-').replace('×','*').replace('÷','/').replace('（','(').replace('）',')').replace('，',',');
        this.variables=variables;
    }
    public static String calculate(String text,Map<String,BigDecimal> variables) {
        Expression parser=new Expression(text,variables);
        return parser.parse();
    }
    public static void validate(String text,Map<String,BigDecimal> variables) {
        Expression parser=new Expression(text,variables);
        parser.checkingSyntax=true;
        parser.parse();
    }
    private String parse() {
        BigDecimal result=sum();
        spaces();
        if(index!=text.length()) throw new IllegalArgumentException("请检查第 "+(index+1)+" 个字符");
        return result.setScale(4,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    private void spaces() {
        while(index<text.length() && Character.isWhitespace(text.charAt(index))) index++;
    }
    private boolean eat(char c) {
        spaces();
        if(index<text.length() && text.charAt(index)==c){index++;return true;}
        return false;
    }
    private BigDecimal sum() {
        BigDecimal value=product();
        while(true) {
            if(eat('+')) value=value.add(product(),MC);
            else if(eat('-')) value=value.subtract(product(),MC);
            else return value;
        }
    }
    private BigDecimal product() {
        BigDecimal value=atom();
        while(true) {
            if(eat('*')) value=value.multiply(atom(),MC);
            else if(eat('/')) {
                BigDecimal divisor=atom();
                if(checkingSyntax) continue;
                if(divisor.signum()==0) throw new IllegalArgumentException("除数不能为零");
                value=value.divide(divisor,MC);
            } else return value;
        }
    }
    private BigDecimal atom() {
        if(++depth>24) throw new IllegalArgumentException("公式嵌套过深");
        try {
            if(eat('-')) return atom().negate();
            if(eat('+')) return atom();
            if(eat('(')) { BigDecimal result=sum(); close(); return result; }
            spaces();
            int start=index;
            while(index<text.length() && (Character.isDigit(text.charAt(index)) || text.charAt(index)=='.')) index++;
            if(index>start) return new BigDecimal(text.substring(start,index),MC);
            while(index<text.length() && Character.isLetterOrDigit(text.charAt(index))) index++;
            String name=text.substring(start,index);
            if(name.isEmpty()) throw new IllegalArgumentException("请填写数字或变量");
            if(!eat('(')) {
                BigDecimal number=variables.get(name);
                if(number==null) throw new IllegalArgumentException("未定义的变量 "+name);
                return number;
            }
            BigDecimal a=sum();
            switch(name) {
                case "max": case "min":
                    if(!eat(',')) throw new IllegalArgumentException("请用逗号隔开两个参数");
                    BigDecimal b=sum(); close(); return name.equals("max") ? a.max(b) : a.min(b);
                case "ceil": case "floor":
                    close(); return a.setScale(0,name.equals("ceil")?RoundingMode.CEILING:RoundingMode.FLOOR);
                default: throw new IllegalArgumentException("不支持此函数");
            }
        } finally { depth--; }
    }
    private void close() { if(!eat(')')) throw new IllegalArgumentException("缺少右括号"); }
}
