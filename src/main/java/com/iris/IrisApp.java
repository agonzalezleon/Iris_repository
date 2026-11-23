package com.iris;import com.iris.ui.MainFrame;import javax.swing.*;
public final class IrisApp{public static void main(String[]a){SwingUtilities.invokeLater(()->new MainFrame().setVisible(true));}}
