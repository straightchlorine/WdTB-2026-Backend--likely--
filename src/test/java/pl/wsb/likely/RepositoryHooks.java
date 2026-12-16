package pl.wsb.likely;

import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.repository.Repository;

import java.util.function.Consumer;

/**
 * Lets a test run code right after any repository call, in the thread that made it, to inject a
 * failure or to make two threads meet. A spy cannot do this: Mockito cannot call the real method of
 * a Spring Data repository, which is only an interface.
 */
@TestConfiguration(proxyBeanMethods = false)
public class RepositoryHooks {

    private static volatile Consumer<MethodInvocation> afterCall;

    public static void afterCall(Consumer<MethodInvocation> hook) {
        afterCall = hook;
    }

    public static void clear() {
        afterCall = null;
    }

    @Bean
    static BeanPostProcessor repositoryHooksPostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (!(bean instanceof Repository<?, ?>)) {
                    return bean;
                }

                ProxyFactory factory = new ProxyFactory(bean);
                factory.addAdvice(
                        (MethodInterceptor)
                                call -> {
                                    Object result = call.proceed();
                                    Consumer<MethodInvocation> hook = afterCall;

                                    if (hook != null) {
                                        hook.accept(call);
                                    }

                                    return result;
                                });

                return factory.getProxy();
            }
        };
    }
}
